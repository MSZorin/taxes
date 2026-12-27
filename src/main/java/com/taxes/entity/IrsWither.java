package com.taxes.entity;

import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.taxes.TaxesMod;
import com.taxes.tax.TaxesEngine;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// immortal irs wither: no grief, hunts its evader.
public class IrsWither extends WitherBoss {
	private static final Component BOSS_NAME = Component.literal("INTERNAL REVENUE SERVICE");
	private static final Component ENTITY_NAME = Component.literal("Internal Revenue Service");
	private static final double STRIKE_RANGE = 18.0;
	private static final double FAR_TELEPORT_RANGE = 36.0;
	private static final double NEAR_TELEPORT_RANGE = 16.0;
	private static final float STRIKE_DAMAGE = 80.0f;
	private static final int STRIKE_INTERVAL = 25;
	private static final int TELEPORT_COOLDOWN = 80;

	private final ServerBossEvent irsBossEvent;
	private String evaderUuid = "";
	private int strikeCooldown = 20;
	private int teleportCooldown;

	public IrsWither(EntityType<? extends WitherBoss> type, Level level) {
		super(type, level);
		this.irsBossEvent = new ServerBossEvent(this.getUUID(), BOSS_NAME, BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
		this.setInvulnerableTicks(0);
		// kill vanilla goals, keep flight movement.
		this.goalSelector.removeAllGoals(goal -> true);
		this.targetSelector.removeAllGoals(goal -> true);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
				.add(Attributes.MAX_HEALTH, 1024.0)
				.add(Attributes.MOVEMENT_SPEED, 0.7)
				.add(Attributes.FLYING_SPEED, 0.7)
				.add(Attributes.FOLLOW_RANGE, 128.0)
				.add(Attributes.ATTACK_DAMAGE, 40.0)
				.add(Attributes.ARMOR, 20.0)
				.add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
	}

	public void setEvader(ServerPlayer player) {
		this.evaderUuid = player.getUUID().toString();
		this.setCustomName(ENTITY_NAME);
		this.setCustomNameVisible(true);
		this.setTarget(player);
		for (int i = 0; i < 3; i++) {
			this.setAlternativeTarget(i, player.getId());
		}
	}

	public String getEvaderUuid() {
		return this.evaderUuid;
	}

	@Nullable
	private ServerPlayer resolveEvader(ServerLevel level) {
		if (this.evaderUuid == null || this.evaderUuid.isBlank()) {
			return null;
		}
		UUID id;
		try {
			id = UUID.fromString(this.evaderUuid);
		} catch (IllegalArgumentException ignored) {
			return null;
		}
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
		if (player == null || !player.isAlive() || player.isSpectator() || player.level() != level) {
			return null;
		}
		return player;
	}

	private DamageSource irsDamage(ServerLevel level) {
		Holder<DamageType> type = level.getServer().registryAccess()
				.lookupOrThrow(Registries.DAMAGE_TYPE)
				.getOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.fromNamespaceAndPath(TaxesMod.MOD_ID, "irs")));
		return new DamageSource(type, this, this);
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		// stale or duplicate wither retires itself.
		if (!TaxesEngine.ownsWither(this.evaderUuid, this.getUUID())) {
			this.discard();
			return;
		}
		if (!TaxesEngine.irsAntiGrief()) {
			// safeguard off = vanilla wither ai.
			super.customServerAiStep(level);
		}
		this.irsBossEvent.setProgress(Math.max(0.0f, Math.min(1.0f, this.getHealth() / this.getMaxHealth())));
		if (this.strikeCooldown > 0) {
			this.strikeCooldown--;
		}
		if (this.teleportCooldown > 0) {
			this.teleportCooldown--;
		}
		ServerPlayer evader = this.resolveEvader(level);
		if (evader == null) {
			this.setTarget(null);
			for (int i = 0; i < 3; i++) {
				this.setAlternativeTarget(i, 0);
			}
			return;
		}
		this.setTarget(evader);
		for (int i = 0; i < 3; i++) {
			this.setAlternativeTarget(i, evader.getId());
		}
		double distSq = this.distanceToSqr(evader);
		if (distSq > FAR_TELEPORT_RANGE * FAR_TELEPORT_RANGE
				|| (distSq > NEAR_TELEPORT_RANGE * NEAR_TELEPORT_RANGE && this.teleportCooldown <= 0)) {
			this.teleportNear(level, evader);
			distSq = this.distanceToSqr(evader);
		}
		if (distSq <= STRIKE_RANGE * STRIKE_RANGE && this.strikeCooldown <= 0) {
			evader.hurtServer(level, this.irsDamage(level), STRIKE_DAMAGE);
			this.strikeCooldown = STRIKE_INTERVAL;
			level.playSound(null, evader.getX(), evader.getY(), evader.getZ(), SoundEvents.WITHER_HURT, SoundSource.HOSTILE, 1.0f, 0.7f);
		}
	}

	private void teleportNear(ServerLevel level, ServerPlayer evader) {
		double x = evader.getX() + (this.random.nextDouble() - 0.5) * 10.0;
		double z = evader.getZ() + (this.random.nextDouble() - 0.5) * 10.0;
		double y = Math.min(evader.getY() + 4.0 + this.random.nextDouble() * 2.0, level.getMaxY() - 2.0);
		this.teleportTo(level, x, y, z, Set.of(), this.getYRot(), this.getXRot(), false);
		this.teleportCooldown = TELEPORT_COOLDOWN;
	}

	@Override
	public void startSeenByPlayer(ServerPlayer player) {
		this.irsBossEvent.addPlayer(player);
		this.irsBossEvent.setProgress(Math.max(0.0f, Math.min(1.0f, this.getHealth() / this.getMaxHealth())));
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer player) {
		this.irsBossEvent.removePlayer(player);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public void checkDespawn() {
		// only the engine ends the audit.
	}

	@Override
	protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean recentlyHit) {
		// no loot.
	}

	@Override
	public void remove(RemovalReason reason) {
		this.irsBossEvent.removeAllPlayers();
		super.remove(reason);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putString("Evader", this.evaderUuid);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.evaderUuid = input.getStringOr("Evader", "");
		this.setInvulnerableTicks(0);
	}

	// checks if this wither hunts a player.
	public boolean isHunting(UUID playerId) {
		return playerId != null && this.evaderUuid != null && this.evaderUuid.equals(playerId.toString());
	}

	@Override
	public boolean isPickable() {
		return true;
	}

	@Override
	public boolean isPushable() {
		return false;
	}
}
