package com.taxes.tax;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.taxes.config.TaxConfig;
import com.taxes.data.PlayerTaxState;
import com.taxes.data.TaxNotice;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

// gathers storage, totals items, deducts on pay.
public final class TaxStorage {
	private TaxStorage() {
	}

	public record Source(Container container) {
	}

	public static final class Snapshot {
		public final Map<Identifier, Long> counts = new LinkedHashMap<>();
		public long total;

		public List<TaxNotice.NoticeLine> lines() {
			List<Map.Entry<Identifier, Long>> entries = new ArrayList<>(counts.entrySet());
			entries.sort((left, right) -> {
				int byCount = Long.compare(right.getValue(), left.getValue());
				return byCount != 0 ? byCount : left.getKey().toString().compareTo(right.getKey().toString());
			});
			List<TaxNotice.NoticeLine> out = new ArrayList<>(entries.size());
			for (Map.Entry<Identifier, Long> entry : entries) {
				out.add(new TaxNotice.NoticeLine(entry.getKey().toString(), entry.getValue()));
			}
			return out;
		}
	}

	// order: inventory, ender chest, nearby, linked.
	public static List<Source> containers(ServerPlayer player, TaxConfig config, PlayerTaxState state) {
		List<Source> out = new ArrayList<>();
		if (config.includeInventory) {
			out.add(new Source(player.getInventory()));
		}
		if (config.includeEnderChest) {
			out.add(new Source(player.getEnderChestInventory()));
		}
		ServerLevel level = (ServerLevel) player.level();
		String dimension = level.dimension().identifier().toString();
		Set<BlockPos> seen = new HashSet<>();
		if (config.includeNearbyChests && config.nearbyChestRadius > 0) {
			BlockPos center = player.blockPosition();
			int radius = config.nearbyChestRadius;
			for (BlockPos cursor : BlockPos.betweenClosed(center.getX() - radius, center.getY() - radius,
					center.getZ() - radius, center.getX() + radius, center.getY() + radius, center.getZ() + radius)) {
				BlockPos pos = canonicalPos(level, cursor.immutable());
				if (!seen.add(pos)) {
					continue;
				}
				Container container = containerAtCanonical(level, pos);
				if (container != null) {
					out.add(new Source(container));
				}
			}
		}
		if (config.includeLinkedChests && state != null) {
			for (PlayerTaxState.LinkedChest link : state.linkedChests) {
				if (link == null || link.dimension == null || !link.dimension.equals(dimension)) {
					continue;
				}
				BlockPos pos = canonicalPos(level, new BlockPos(link.x, link.y, link.z));
				if (!seen.add(pos)) {
					continue;
				}
				Container container = containerAtCanonical(level, pos);
				if (container != null) {
					out.add(new Source(container));
				}
			}
		}
		return out;
	}

	// double chest = one block, lower corner wins.
	public static BlockPos canonicalPos(ServerLevel level, BlockPos pos) {
		if (!level.isLoaded(pos)) {
			return pos;
		}
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)
				&& state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			BlockPos other = ChestBlock.getConnectedBlockPos(pos, state);
			return comparePos(other, pos) < 0 ? other : pos;
		}
		return pos;
	}

	private static int comparePos(BlockPos left, BlockPos right) {
		int byX = Integer.compare(left.getX(), right.getX());
		if (byX != 0) {
			return byX;
		}
		int byY = Integer.compare(left.getY(), right.getY());
		return byY != 0 ? byY : Integer.compare(left.getZ(), right.getZ());
	}

	// chests, barrels, shulker boxes only.
	public static Container containerAt(ServerLevel level, BlockPos pos) {
		return containerAtCanonical(level, canonicalPos(level, pos));
	}

	private static Container containerAtCanonical(ServerLevel level, BlockPos pos) {
		if (!level.isLoaded(pos)) {
			return null;
		}
		BlockEntity blockEntity = level.getBlockEntity(pos);
		if (blockEntity instanceof ChestBlockEntity chest) {
			BlockState state = level.getBlockState(pos);
			if (state.getBlock() instanceof ChestBlock chestBlock) {
				Container combined = ChestBlock.getContainer(chestBlock, state, level, pos, true);
				if (combined != null) {
					return combined;
				}
			}
			return chest;
		}
		if (blockEntity instanceof BarrelBlockEntity || blockEntity instanceof ShulkerBoxBlockEntity) {
			if (blockEntity instanceof Container container) {
				return container;
			}
		}
		return null;
	}

	public static Snapshot snapshot(ServerPlayer player, TaxConfig config, PlayerTaxState state, Set<Identifier> mobDrops) {
		Snapshot snapshot = new Snapshot();
		for (Source source : containers(player, config, state)) {
			Container container = source.container();
			int size = container.getContainerSize();
			for (int slot = 0; slot < size; slot++) {
				ItemStack stack = container.getItem(slot);
				if (!TaxRules.isEligible(stack, config, mobDrops)) {
					continue;
				}
				Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
				snapshot.counts.merge(id, (long) stack.getCount(), Long::sum);
				snapshot.total += stack.getCount();
			}
		}
		return snapshot;
	}

	// takes items up to amount, returns what was taken.
	public static long deduct(ServerPlayer player, TaxConfig config, PlayerTaxState state, Set<Identifier> mobDrops,
			long amount) {
		if (amount <= 0L) {
			return 0L;
		}
		long remaining = amount;
		for (Source source : containers(player, config, state)) {
			if (remaining <= 0L) {
				break;
			}
			Container container = source.container();
			int size = container.getContainerSize();
			boolean changed = false;
			for (int slot = 0; slot < size && remaining > 0L; slot++) {
				ItemStack stack = container.getItem(slot);
				if (!TaxRules.isEligible(stack, config, mobDrops)) {
					continue;
				}
				int take = (int) Math.min((long) stack.getCount(), remaining);
				if (take <= 0) {
					continue;
				}
				int left = stack.getCount() - take;
				if (left <= 0) {
					container.setItem(slot, ItemStack.EMPTY);
				} else {
					ItemStack replacement = stack.copy();
					replacement.setCount(left);
					container.setItem(slot, replacement);
				}
				remaining -= take;
				changed = true;
			}
			if (changed) {
				container.setChanged();
			}
		}
		if (player.inventoryMenu != null) {
			player.inventoryMenu.broadcastChanges();
		}
		if (player.containerMenu != null && player.containerMenu != player.inventoryMenu) {
			player.containerMenu.broadcastChanges();
		}
		return amount - remaining;
	}
}
