package com.taxes.tax;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;

import com.taxes.config.TaxConfig;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootTable;

// picks taxable items and mob drop ids.
public final class TaxRules {
	private TaxRules() {
	}

	public static boolean isEligible(ItemStack stack, TaxConfig config, Set<Identifier> mobDrops) {
		if (stack.isEmpty()) {
			return false;
		}
		Item item = stack.getItem();
		Identifier id = BuiltInRegistries.ITEM.getKey(item);
		String rawId = id.toString();
		if (config.exemptItems.contains(rawId)) {
			return false;
		}
		if (config.alwaysTaxItems.contains(rawId)) {
			return true;
		}
		boolean stack64 = stack.getMaxStackSize() == 64;
		if (config.onlyStack64) {
			if (!stack64) {
				return false;
			}
		} else if (!stack64 && !config.taxNonStack64) {
			return false;
		}
		Holder<Item> holder = BuiltInRegistries.ITEM.wrapAsHolder(item);
		boolean weapon = holder.is(ItemTags.SWORDS)
				|| holder.is(ItemTags.AXES)
				|| holder.is(ItemTags.SPEARS)
				|| holder.is(ItemTags.BOW_ENCHANTABLE)
				|| holder.is(ItemTags.CROSSBOW_ENCHANTABLE)
				|| holder.is(ItemTags.TRIDENT_ENCHANTABLE)
				|| holder.is(ItemTags.MACE_ENCHANTABLE);
		boolean tool = holder.is(ItemTags.PICKAXES)
				|| holder.is(ItemTags.SHOVELS)
				|| holder.is(ItemTags.HOES)
				|| holder.is(ItemTags.AXES);
		boolean armor = holder.is(ItemTags.HEAD_ARMOR)
				|| holder.is(ItemTags.CHEST_ARMOR)
				|| holder.is(ItemTags.LEG_ARMOR)
				|| holder.is(ItemTags.FOOT_ARMOR);
		boolean mobDrop = mobDrops.contains(id);
		if (weapon && !config.taxWeapons) {
			return false;
		}
		if (tool && !config.taxTools) {
			return false;
		}
		if (armor && !config.taxArmor) {
			return false;
		}
		if (mobDrop && !config.taxMobDrops) {
			return false;
		}
		return true;
	}

	// scans loot tables for mob drops.
	public static Set<Identifier> computeMobDrops(MinecraftServer server) {
		Set<Identifier> out = new HashSet<>();
		Set<Identifier> visited = new HashSet<>();
		final RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, server.registryAccess());
		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			Optional<ResourceKey<LootTable>> key = type.getDefaultLootTable();
			if (key.isEmpty()) {
				continue;
			}
			collectFromTable(server, ops, key.get(), out, visited, 0);
		}
		return out;
	}

	private static void collectFromTable(MinecraftServer server, RegistryOps<JsonElement> ops, ResourceKey<LootTable> key,
			Set<Identifier> out, Set<Identifier> visited, int depth) {
		if (depth > 8 || !visited.add(key.identifier())) {
			return;
		}
		try {
			LootTable table = server.reloadableRegistries().getLootTable(key);
			if (table == null || table == LootTable.EMPTY) {
				return;
			}
			DataResult<JsonElement> encoded = LootTable.DIRECT_CODEC.encodeStart(ops, table);
			Optional<JsonElement> json = encoded.result();
			if (json.isEmpty()) {
				return;
			}
			walk(json.get(), server, ops, out, visited, depth);
		} catch (RuntimeException ignored) {
			// skip bad loot tables.
		}
	}

	private static void walk(JsonElement element, MinecraftServer server, RegistryOps<JsonElement> ops, Set<Identifier> out,
			Set<Identifier> visited, int depth) {
		if (element == null) {
			return;
		}
		if (element.isJsonArray()) {
			JsonArray array = element.getAsJsonArray();
			for (JsonElement child : array) {
				walk(child, server, ops, out, visited, depth);
			}
			return;
		}
		if (!element.isJsonObject()) {
			return;
		}
		JsonObject object = element.getAsJsonObject();
		String type = stringField(object, "type");
		if ("minecraft:item".equals(type)) {
			Identifier id = parseId(stringField(object, "name"));
			if (id != null) {
				out.add(id);
			}
		} else if ("minecraft:tag".equals(type)) {
			Identifier id = parseId(stringField(object, "name"));
			if (id != null) {
				TagKey<Item> tag = TagKey.create(Registries.ITEM, id);
				for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) {
					out.add(BuiltInRegistries.ITEM.getKey(holder.value()));
				}
			}
		} else if ("minecraft:loot_table".equals(type) && depth < 8) {
			Identifier id = parseId(stringField(object, "value"));
			if (id != null) {
				collectFromTable(server, ops, ResourceKey.create(Registries.LOOT_TABLE, id), out, visited, depth + 1);
			}
		}
		for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
			walk(entry.getValue(), server, ops, out, visited, depth);
		}
	}

	private static String stringField(JsonObject object, String name) {
		JsonElement value = object.get(name);
		if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
			return value.getAsString();
		}
		return null;
	}

	private static Identifier parseId(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		return Identifier.tryParse(raw.contains(":") ? raw : "minecraft:" + raw);
	}
}
