package com.taxes.tax;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.taxes.TaxesMod;
import com.taxes.config.TaxConfig;
import com.taxes.data.PlayerTaxState;
import com.taxes.data.TaxNotice;
import com.taxes.data.TaxWorldData;
import com.taxes.entity.IrsWither;
import com.taxes.entity.TaxesEntities;
import com.taxes.net.TaxesPayloads;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

// tax loop: notices, plans, debt, irs.
public final class TaxesEngine {
	private static final int CHECK_INTERVAL = 10;
	private static final int AUTOSAVE_INTERVAL = 6000;
	private static final int MAX_LINKED_CHESTS = 16;
	private static final double LINK_REACH = 6.0;

	private static MinecraftServer server;
	private static TaxConfig config;
	private static TaxWorldData data;
	private static Set<Identifier> mobDrops = Set.of();

	private TaxesEngine() {
	}

	public static void onServerStarted(MinecraftServer started) {
		server = started;
		config = TaxStore.loadConfig(started);
		data = TaxStore.loadState(started);
		refreshMobDrops(started);
		cleanupOrphanWithers(started);
		TaxStore.saveState(started, data);
		TaxesMod.LOGGER.info("taxes ready: {} tracked players, {} mob drop item ids", data.players.size(),
				mobDrops.size());
	}

	public static void onServerStopping(MinecraftServer stopping) {
		if (server == stopping && data != null) {
			TaxStore.saveState(stopping, data);
		}
		server = null;
		config = null;
		data = null;
		mobDrops = Set.of();
	}

	public static void onDataPackReload(MinecraftServer reloaded, boolean success) {
		if (server == reloaded && success) {
			refreshMobDrops(reloaded);
		}
	}

	private static void refreshMobDrops(MinecraftServer current) {
		try {
			mobDrops = Set.copyOf(TaxRules.computeMobDrops(current));
		} catch (RuntimeException exception) {
			TaxesMod.LOGGER.error("could not scan mob loot tables for drop ids", exception);
			mobDrops = Set.of();
		}
	}

	private static void cleanupOrphanWithers(MinecraftServer current) {
		try {
			for (ServerLevel level : current.getAllLevels()) {
				List<Entity> orphans = new ArrayList<>();
				for (Entity entity : level.getAllEntities()) {
					if (!(entity instanceof IrsWither wither)) {
						continue;
					}
					String evaderId = wither.getEvaderUuid();
					PlayerTaxState state = evaderId == null ? null : data.players.get(evaderId);
					if (state != null && state.evading) {
						state.irsWitherUuid = wither.getUUID().toString();
					} else {
						orphans.add(wither);
					}
				}
				for (Entity orphan : orphans) {
					orphan.discard();
				}
			}
		} catch (RuntimeException exception) {
			TaxesMod.LOGGER.warn("could not clean up old irs withers", exception);
		}
	}

	public static TaxConfig config() {
		return config;
	}

	public static void onServerTick(MinecraftServer ticking) {
		if (data == null || config == null || server != ticking) {
			return;
		}
		int ticks = ticking.getTickCount();
		if (ticks % CHECK_INTERVAL == 0) {
			periodicCheck();
		}
		if (ticks > 0 && ticks % AUTOSAVE_INTERVAL == 0) {
			TaxStore.saveState(ticking, data);
		}
	}

	private static void periodicCheck() {
		long now = clock();
		long day = TaxMath.currentDay(now);
		for (var entry : data.players.entrySet()) {
			PlayerTaxState state = entry.getValue();
			if (state == null || !state.deferredActive || now < state.deferredDueTime) {
				continue;
			}
			UUID id = parseUuid(entry.getKey());
			ServerPlayer online = id == null ? null : server.getPlayerList().getPlayer(id);
			processDeadline(state, online, now, day);
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			PlayerTaxState state = stateOf(player);
			if (state == null) {
				continue;
			}
			if (state.evading) {
				ensureWither(player, state);
				continue;
			}
			if (state.pendingNoticeId != 0L || state.deferredActive) {
				continue;
			}
			if (state.deferredNoticeDue) {
				openDeferredNotice(player, state, now, day);
				continue;
			}
			if (shouldTax(player) && !player.isSleeping() && day >= state.nextTaxDay) {
				openRegularNotice(player, state, now, day);
			}
		}
	}

	private static void processDeadline(PlayerTaxState state, ServerPlayer online, long now, long day) {
		long penalty = TaxMath.debtInterest(state.debt, config.debtInterestPercent);
		state.debt = state.debt + penalty;
		state.deferredPenalty = penalty;
		state.deferredActive = false;
		state.deferredDueTime = 0L;
		state.deferredNoticeDue = true;
		if (online != null) {
			openDeferredNotice(online, state, now, day);
		} else {
			saveState();
		}
	}

	private static void openRegularNotice(ServerPlayer player, PlayerTaxState state, long now, long day) {
		TaxStorage.Snapshot snapshot = TaxStorage.snapshot(player, config, state, mobDrops);
		long baseTax = TaxMath.baseTax(snapshot.total, config.taxRatePercent);
		long priorDebt = state.debt;
		long interest = TaxMath.debtInterest(priorDebt, config.debtInterestPercent);
		long totalDue = baseTax + priorDebt + interest;

		TaxNotice notice = new TaxNotice();
		notice.kind = 0;
		notice.noticeId = data.nextNoticeId++;
		notice.baseTax = baseTax;
		notice.priorDebt = priorDebt;
		notice.debtInterest = interest;
		// pay-later interest preview.
		notice.planInterest = TaxMath.planInterest(totalDue, config.paymentPlanInterestPercent);
		notice.totalDue = totalDue;
		notice.ratePercent = config.taxRatePercent;
		notice.eligibleTotal = snapshot.total;
		notice.delayDays = config.paymentPlanDelayDays;
		notice.planInterestPercent = config.paymentPlanInterestPercent;
		notice.lines = snapshot.lines();

		state.debt = totalDue;
		state.pendingNoticeId = notice.noticeId;
		state.pendingDeferred = false;
		state.pendingTotalDue = totalDue;
		state.pendingNoticeJson = notice.toJson();
		state.noticesOpened++;
		state.totalAssessed += baseTax + interest;
		state.nextTaxDay = day + config.taxIntervalDays;
		state.deferredPenalty = 0L;
		state.deferredNoticeDue = false;
		saveState();
		ServerPlayNetworking.send(player, new TaxesPayloads.OpenNotice(state.pendingNoticeJson));
	}

	private static void openDeferredNotice(ServerPlayer player, PlayerTaxState state, long now, long day) {
		TaxStorage.Snapshot snapshot = TaxStorage.snapshot(player, config, state, mobDrops);
		TaxNotice notice = new TaxNotice();
		notice.kind = 1;
		notice.noticeId = data.nextNoticeId++;
		notice.baseTax = 0L;
		notice.debtInterest = state.deferredPenalty;
		notice.priorDebt = Math.max(0L, state.debt - state.deferredPenalty);
		// defer-again interest preview.
		notice.planInterest = TaxMath.planInterest(state.debt, config.paymentPlanInterestPercent);
		notice.totalDue = state.debt;
		notice.ratePercent = config.taxRatePercent;
		notice.eligibleTotal = snapshot.total;
		notice.delayDays = config.paymentPlanDelayDays;
		notice.planInterestPercent = config.paymentPlanInterestPercent;
		notice.lines = snapshot.lines();

		state.pendingNoticeId = notice.noticeId;
		state.pendingDeferred = true;
		state.pendingTotalDue = state.debt;
		state.pendingNoticeJson = notice.toJson();
		state.noticesOpened++;
		state.deferredNoticeDue = false;
		saveState();
		ServerPlayNetworking.send(player, new TaxesPayloads.OpenNotice(state.pendingNoticeJson));
	}

	public static void onPlayerJoin(ServerPlayer player) {
		if (data == null || config == null || server == null) {
			return;
		}
		PlayerTaxState state = getOrCreate(player);
		state.name = player.getPlainTextName();
		long now = clock();
		long day = TaxMath.currentDay(now);
		if (state.nextTaxDay <= 0L) {
			state.nextTaxDay = day + config.taxIntervalDays;
		}
		if (state.pendingNoticeId != 0L && state.pendingNoticeJson != null && !state.pendingNoticeJson.isBlank()) {
			ServerPlayNetworking.send(player, new TaxesPayloads.OpenNotice(state.pendingNoticeJson));
			saveState();
		} else if (state.deferredNoticeDue) {
			openDeferredNotice(player, state, now, day);
		} else if (state.evading) {
			ensureWither(player, state);
			saveState();
			player.sendSystemMessage(line("You are still evading the IRS. Outstanding balance: "
					+ fmt(state.debt) + " items.", ChatFormatting.DARK_RED));
		} else {
			saveState();
		}
	}

	public static void onPlayerLeave(ServerPlayer player) {
		if (data == null || server == null) {
			return;
		}
		PlayerTaxState state = stateOf(player);
		if (state == null) {
			return;
		}
		state.name = player.getPlainTextName();
		if (state.evading) {
			discardWither(player, state);
		}
		saveState();
	}

	public static void onPlayerWake(ServerPlayer player) {
		if (data == null || config == null || server == null || player.isSleeping()) {
			return;
		}
		PlayerTaxState state = stateOf(player);
		if (state == null || state.pendingNoticeId != 0L || state.deferredActive || state.evading
				|| state.deferredNoticeDue) {
			return;
		}
		long now = clock();
		long day = TaxMath.currentDay(now);
		if (shouldTax(player) && day >= state.nextTaxDay) {
			openRegularNotice(player, state, now, day);
		}
	}

	public static void onPlayerDeath(ServerPlayer player) {
		if (data == null || server == null) {
			return;
		}
		PlayerTaxState state = stateOf(player);
		if (state == null || !state.evading) {
			return;
		}
		discardWither(player, state);
		state.evading = false;
		long day = TaxMath.currentDay(clock());
		state.nextTaxDay = day + config.taxIntervalDays;
		saveState();
		broadcast(line("The IRS has finished auditing " + player.getPlainTextName() + ". Outstanding balance: "
				+ fmt(state.debt) + " items.", ChatFormatting.GOLD));
	}

	public static void handleChoice(ServerPlayer player, long noticeId, int choice) {
		if (server == null || config == null || player == null) {
			return;
		}
		PlayerTaxState state = stateOf(player);
		if (state == null || state.pendingNoticeId == 0L || state.pendingNoticeId != noticeId) {
			return;
		}
		if (choice < 0 || choice > 2) {
			return;
		}
		long now = clock();
		long day = TaxMath.currentDay(now);
		if (choice == 0) {
			payNow(player, state, day);
		} else if (choice == 1) {
			payLater(player, state, now);
		} else {
			startEvasion(player, state, day);
		}
	}

	private static void payNow(ServerPlayer player, PlayerTaxState state, long day) {
		long totalDue = state.pendingTotalDue;
		long paid = TaxStorage.deduct(player, config, state, mobDrops, totalDue);
		long remaining = Math.max(0L, totalDue - paid);
		state.debt = remaining;
		state.totalPaid += paid;
		clearPending(state);
		state.deferredActive = false;
		state.deferredDueTime = 0L;
		state.deferredPenalty = 0L;
		state.deferredNoticeDue = false;
		state.nextTaxDay = day + config.taxIntervalDays;
		saveState();
		if (remaining <= 0L) {
			player.sendSystemMessage(line("Paid " + fmt(paid) + " items. Your tax balance is settled.",
					ChatFormatting.GREEN));
		} else if (paid <= 0L) {
			player.sendSystemMessage(line("Nothing taxable was handed over. The full " + fmt(remaining)
					+ " items stays on your balance as debt.", ChatFormatting.GOLD));
		} else {
			player.sendSystemMessage(line("Handed over " + fmt(paid) + " items. Shortfall of " + fmt(remaining)
					+ " items rolled into your debt.", ChatFormatting.GOLD));
		}
		ServerLevel level = (ServerLevel) player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS,
				0.7f, 1.1f);
	}

	private static void payLater(ServerPlayer player, PlayerTaxState state, long now) {
		long totalDue = state.pendingTotalDue;
		long planInterest = TaxMath.planInterest(totalDue, config.paymentPlanInterestPercent);
		long newDebt = totalDue + planInterest;
		state.debt = newDebt;
		state.totalDeferred += totalDue;
		state.deferredActive = true;
		state.deferredDueTime = TaxMath.dueTime(now, config.paymentPlanDelayDays);
		state.deferredPenalty = 0L;
		state.deferredNoticeDue = false;
		clearPending(state);
		saveState();
		broadcast(line(player.getPlainTextName() + " delayed their tax payment. The meter is running.",
				ChatFormatting.YELLOW));
		player.sendSystemMessage(line("New balance: " + fmt(newDebt) + " items (added " + fmt(planInterest)
				+ " interest). Due in " + config.paymentPlanDelayDays + " days.", ChatFormatting.GOLD));
		ServerLevel level = (ServerLevel) player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.NOTE_BLOCK_PLING,
				SoundSource.PLAYERS, 0.8f, 0.7f);
	}

	private static void startEvasion(ServerPlayer player, PlayerTaxState state, long day) {
		long owed = state.pendingTotalDue;
		clearPending(state);
		state.debt = owed;
		state.deferredActive = false;
		state.deferredDueTime = 0L;
		state.deferredPenalty = 0L;
		state.deferredNoticeDue = false;
		state.evading = true;
		state.evasionCount++;
		state.nextTaxDay = day + config.taxIntervalDays;
		ensureWither(player, state);
		saveState();
		broadcast(line("TAX EVASION: " + player.getPlainTextName() + " refused to pay " + fmt(owed)
				+ " items. The IRS is on the way.", ChatFormatting.DARK_RED, ChatFormatting.BOLD));
		ServerLevel level = (ServerLevel) player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WITHER_SPAWN,
				SoundSource.HOSTILE, 1.0f, 0.8f);
	}

	private static void ensureWither(ServerPlayer player, PlayerTaxState state) {
		IrsWither wither = findWither(player, state);
		if (wither != null) {
			if (wither.level() != player.level()) {
				wither.discard();
			} else {
				if (!player.getStringUUID().equals(wither.getEvaderUuid())) {
					wither.setEvader(player);
				}
				return;
			}
		}
		ServerLevel level = (ServerLevel) player.level();
		IrsWither spawned = TaxesEntities.IRS_WITHER.create(level, EntitySpawnReason.EVENT);
		if (spawned == null) {
			TaxesMod.LOGGER.warn("could not create irs wither for {}", player.getPlainTextName());
			return;
		}
		double x = player.getX() + (level.getRandom().nextDouble() - 0.5) * 6.0;
		double z = player.getZ() + (level.getRandom().nextDouble() - 0.5) * 6.0;
		double y = Math.min(player.getY() + 6.0, (double) level.getMaxY() - 4.0);
		spawned.setPos(x, y, z);
		spawned.setEvader(player);
		spawned.setPersistenceRequired();
		if (level.addFreshEntity(spawned)) {
			state.irsWitherUuid = spawned.getUUID().toString();
		} else {
			spawned.discard();
			TaxesMod.LOGGER.warn("could not spawn irs wither for {}", player.getPlainTextName());
		}
	}

	private static IrsWither findWither(ServerPlayer player, PlayerTaxState state) {
		if (state.irsWitherUuid == null || state.irsWitherUuid.isBlank()) {
			return null;
		}
		UUID id = parseUuid(state.irsWitherUuid);
		if (id != null) {
			Entity entity = player.level().getEntityInAnyDimension(id);
			if (entity instanceof IrsWither wither && wither.isAlive()) {
				return wither;
			}
		}
		state.irsWitherUuid = "";
		return null;
	}

	private static void discardWither(ServerPlayer player, PlayerTaxState state) {
		if (state.irsWitherUuid != null && !state.irsWitherUuid.isBlank()) {
			UUID id = parseUuid(state.irsWitherUuid);
			if (id != null) {
				Entity entity = player.level().getEntityInAnyDimension(id);
				if (entity instanceof IrsWither wither) {
					wither.discard();
				}
			}
		}
		state.irsWitherUuid = "";
	}

	// /taxes trigger: open or resend notice.
	public static boolean forceAssessment(ServerPlayer target) {
		if (server == null || config == null || data == null) {
			return false;
		}
		PlayerTaxState state = getOrCreate(target);
		long now = clock();
		long day = TaxMath.currentDay(now);
		if (state.evading) {
			target.sendSystemMessage(line(target.getPlainTextName()
					+ " is busy evading the IRS. clear that first.", ChatFormatting.RED));
			return false;
		}
		if (state.pendingNoticeId != 0L && state.pendingNoticeJson != null && !state.pendingNoticeJson.isBlank()) {
			ServerPlayNetworking.send(target, new TaxesPayloads.OpenNotice(state.pendingNoticeJson));
			return true;
		}
		if (state.deferredActive) {
			target.sendSystemMessage(line(target.getPlainTextName()
					+ " has an active payment plan, it opens when the deadline hits.", ChatFormatting.RED));
			return false;
		}
		if (state.deferredNoticeDue) {
			openDeferredNotice(target, state, now, day);
			return true;
		}
		openRegularNotice(target, state, now, day);
		return true;
	}

	public static void clearPlayer(ServerPlayer target) {
		if (server == null || config == null || data == null) {
			return;
		}
		PlayerTaxState state = getOrCreate(target);
		if (state.evading) {
			discardWither(target, state);
		}
		List<PlayerTaxState.LinkedChest> links = new ArrayList<>(state.linkedChests);
		PlayerTaxState fresh = new PlayerTaxState();
		fresh.name = target.getPlainTextName();
		fresh.linkedChests = links;
		fresh.nextTaxDay = TaxMath.currentDay(clock()) + config.taxIntervalDays;
		data.players.put(playerKey(target), fresh);
		saveState();
		ServerPlayNetworking.send(target, new TaxesPayloads.CloseNotice());
		target.sendSystemMessage(line("Your tax record has been wiped. Debt, plans, and evasion are gone.",
				ChatFormatting.GREEN));
	}

	public static List<Component> statusLines(ServerPlayer target) {
		List<Component> lines = new ArrayList<>();
		if (server == null || config == null || data == null) {
			lines.add(line("Tax engine is not running.", ChatFormatting.RED));
			return lines;
		}
		PlayerTaxState state = getOrCreate(target);
		long now = clock();
		long day = TaxMath.currentDay(now);
		lines.add(line("Tax status for " + target.getPlainTextName() + ":", ChatFormatting.GOLD));
		lines.add(Component.literal("  Balance due: " + fmt(state.debt) + " items").withStyle(ChatFormatting.WHITE));
		if (state.pendingNoticeId != 0L) {
			lines.add(Component.literal("  Open notice: " + state.pendingNoticeId
					+ (state.pendingDeferred ? " (payment plan due)" : " (assessment)"))
					.withStyle(ChatFormatting.YELLOW));
		} else {
			lines.add(Component.literal("  Open notice: none").withStyle(ChatFormatting.GRAY));
		}
		if (state.deferredActive) {
			long remainingTicks = Math.max(0L, state.deferredDueTime - now);
			lines.add(Component.literal("  Payment plan: active, due in " + formatDays(remainingTicks))
					.withStyle(ChatFormatting.YELLOW));
		} else if (state.deferredNoticeDue) {
			lines.add(Component.literal("  Payment plan: lapsed, final notice waiting").withStyle(ChatFormatting.RED));
		} else {
			lines.add(Component.literal("  Payment plan: none").withStyle(ChatFormatting.GRAY));
		}
		lines.add(Component.literal("  IRS anti-grief: " + (config.irsAntiGrief ? "on" : "OFF (vanilla wither griefing)"))
				.withStyle(config.irsAntiGrief ? ChatFormatting.GRAY : ChatFormatting.RED));
		if (state.evading) {
			lines.add(Component.literal("  Evasion: ACTIVE, irs wither hunting (id " + state.irsWitherUuid + ")")
					.withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD));
		} else {
			lines.add(Component.literal("  Evasion: none").withStyle(ChatFormatting.GRAY));
		}
		long daysLeft = Math.max(0L, state.nextTaxDay - day);
		lines.add(Component.literal("  Next assessment: day " + state.nextTaxDay + " (in " + daysLeft
				+ (daysLeft == 1L ? " day)" : " days)")).withStyle(ChatFormatting.WHITE));
		lines.add(Component.literal("  Linked chests: " + state.linkedChests.size()).withStyle(ChatFormatting.WHITE));
		lines.add(Component.literal("  Lifetime: assessed " + fmt(state.totalAssessed) + ", paid " + fmt(state.totalPaid)
				+ ", deferred " + fmt(state.totalDeferred) + ", notices " + state.noticesOpened + ", evasions "
				+ state.evasionCount).withStyle(ChatFormatting.GRAY));
		lines.add(Component.literal("  Config: rate " + config.taxRatePercent + "%, interval " + config.taxIntervalDays
				+ "d, only-stack-64 " + config.onlyStack64 + ", pay-later +" + config.paymentPlanInterestPercent
				+ "% / " + config.paymentPlanDelayDays + "d, debt interest " + config.debtInterestPercent + "%")
				.withStyle(ChatFormatting.GRAY));
		return lines;
	}

	public static boolean linkAdd(ServerPlayer player) {
		if (data == null || server == null) {
			return false;
		}
		PlayerTaxState state = getOrCreate(player);
		ServerLevel level = (ServerLevel) player.level();
		BlockPos looked = lookedAtContainer(player);
		BlockPos pos = looked == null ? null : TaxStorage.canonicalPos(level, looked);
		if (pos == null) {
			player.sendSystemMessage(line("Look at a chest, barrel, or shulker box within reach first.",
					ChatFormatting.RED));
			return false;
		}
		String dimension = level.dimension().identifier().toString();
		for (PlayerTaxState.LinkedChest link : state.linkedChests) {
			if (link.matches(dimension, pos.getX(), pos.getY(), pos.getZ())) {
				player.sendSystemMessage(line("That container is already linked.", ChatFormatting.YELLOW));
				return true;
			}
		}
		if (state.linkedChests.size() >= MAX_LINKED_CHESTS) {
			player.sendSystemMessage(line("Link limit reached (" + MAX_LINKED_CHESTS + " containers).",
					ChatFormatting.RED));
			return false;
		}
		state.linkedChests.add(new PlayerTaxState.LinkedChest(dimension, pos.getX(), pos.getY(), pos.getZ()));
		saveState();
		player.sendSystemMessage(line("Linked container at " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ()
				+ " in " + dimension + ".", ChatFormatting.GREEN));
		return true;
	}

	public static boolean linkRemove(ServerPlayer player) {
		if (data == null || server == null) {
			return false;
		}
		PlayerTaxState state = getOrCreate(player);
		ServerLevel level = (ServerLevel) player.level();
		BlockPos looked = lookedAtContainer(player);
		BlockPos pos = looked == null ? null : TaxStorage.canonicalPos(level, looked);
		if (pos == null) {
			player.sendSystemMessage(line("Look at a linked chest, barrel, or shulker box within reach first.",
					ChatFormatting.RED));
			return false;
		}
		String dimension = level.dimension().identifier().toString();
		boolean removed = state.linkedChests.removeIf(
				link -> link.matches(dimension, pos.getX(), pos.getY(), pos.getZ()));
		if (!removed) {
			player.sendSystemMessage(line("That container is not linked.", ChatFormatting.YELLOW));
			return false;
		}
		saveState();
		player.sendSystemMessage(line("Unlinked container at " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ()
				+ ".", ChatFormatting.GREEN));
		return true;
	}

	public static List<Component> linkList(ServerPlayer player) {
		List<Component> lines = new ArrayList<>();
		PlayerTaxState state = getOrCreate(player);
		if (state.linkedChests.isEmpty()) {
			lines.add(line("No linked containers.", ChatFormatting.GRAY));
			return lines;
		}
		lines.add(line("Linked containers (" + state.linkedChests.size() + "):", ChatFormatting.GOLD));
		for (PlayerTaxState.LinkedChest link : state.linkedChests) {
			lines.add(Component.literal("  " + link.dimension + " @ " + link.x + ", " + link.y + ", " + link.z)
					.withStyle(ChatFormatting.WHITE));
		}
		return lines;
	}

	public static void linkClear(ServerPlayer player) {
		if (data == null || server == null) {
			return;
		}
		PlayerTaxState state = getOrCreate(player);
		state.linkedChests.clear();
		saveState();
		player.sendSystemMessage(line("Cleared all linked containers.", ChatFormatting.GREEN));
	}

	private static BlockPos lookedAtContainer(ServerPlayer player) {
		HitResult hit = player.pick(LINK_REACH, 1.0f, false);
		if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
			return null;
		}
		BlockPos pos = blockHit.getBlockPos();
		ServerLevel level = (ServerLevel) player.level();
		return TaxStorage.containerAt(level, pos) != null ? pos : null;
	}

	public static void handleConfigRequest(ServerPlayer player) {
		if (server == null || config == null || player == null) {
			return;
		}
		boolean editable = canEditConfig(player);
		ServerPlayNetworking.send(player, new TaxesPayloads.OpenConfig(config.toJson(), editable));
	}

	public static void handleConfigSave(ServerPlayer player, String json) {
		if (server == null || config == null || player == null) {
			return;
		}
		if (!canEditConfig(player)) {
			player.sendSystemMessage(line("You do not have permission to change the tax config.", ChatFormatting.RED));
			return;
		}
		TaxConfig next = TaxConfig.fromJson(json);
		next.normalize();
		config = next;
		TaxStore.saveConfig(server, config);
		player.sendSystemMessage(line("Tax config saved.", ChatFormatting.GREEN));
	}

	// gamemaster or singleplayer host can edit config.
	public static boolean canEditConfig(ServerPlayer player) {
		if (player == null) {
			return false;
		}
		if (player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
			return true;
		}
		MinecraftServer current = player.level().getServer();
		if (current == null || !current.isSingleplayer()) {
			return false;
		}
		try {
			return current.isSingleplayerOwner(new NameAndId(player.getGameProfile()));
		} catch (RuntimeException ignored) {
			return false;
		}
	}

	public static boolean shouldTax(ServerPlayer player) {
		return player != null && player.isAlive() && !player.isSpectator() && !player.isCreative();
	}

	// on by default so the irs doesn't wreck builds.
	public static boolean irsAntiGrief() {
		return config == null || config.irsAntiGrief;
	}

	// only the evader's wither stays alive.
	public static boolean ownsWither(String evaderUuid, UUID witherId) {
		if (data == null || evaderUuid == null || witherId == null) {
			return false;
		}
		PlayerTaxState state = data.players.get(evaderUuid);
		return state != null && state.evading && witherId.toString().equals(state.irsWitherUuid);
	}

	private static long clock() {
		return server.overworld().getOverworldClockTime();
	}

	private static void clearPending(PlayerTaxState state) {
		state.pendingNoticeId = 0L;
		state.pendingDeferred = false;
		state.pendingTotalDue = 0L;
		state.pendingNoticeJson = "";
	}

	private static PlayerTaxState stateOf(ServerPlayer player) {
		if (data == null || player == null) {
			return null;
		}
		return data.players.get(playerKey(player));
	}

	private static PlayerTaxState getOrCreate(ServerPlayer player) {
		PlayerTaxState state = data.players.computeIfAbsent(playerKey(player), key -> new PlayerTaxState());
		state.sanitize();
		return state;
	}

	private static String playerKey(ServerPlayer player) {
		return player.getStringUUID();
	}

	private static UUID parseUuid(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		try {
			return UUID.fromString(raw);
		} catch (IllegalArgumentException ignored) {
			return null;
		}
	}

	private static void saveState() {
		if (server != null && data != null) {
			TaxStore.saveState(server, data);
		}
	}

	private static void broadcast(Component message) {
		if (server != null) {
			server.getPlayerList().broadcastSystemMessage(message, false);
		}
	}

	private static Component line(String text, ChatFormatting... styles) {
		MutableComponent prefix = Component.literal("[Taxes] ").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD);
		return prefix.append(Component.literal(text).withStyle(styles));
	}

	private static String fmt(long value) {
		return String.format(Locale.ROOT, "%,d", value);
	}

	private static String formatDays(long ticks) {
		double days = ticks / (double) TaxMath.TICKS_PER_DAY;
		return String.format(Locale.ROOT, "%.1f days", days);
	}
}
