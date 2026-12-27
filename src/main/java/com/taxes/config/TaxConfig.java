package com.taxes.config;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import net.minecraft.resources.Identifier;

// world config; client edits a copy.
public final class TaxConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final int MAX_LIST_ENTRIES = 512;

	public int taxRatePercent = 25;
	public int taxIntervalDays = 10;
	public boolean onlyStack64 = true;
	public int paymentPlanDelayDays = 2;
	public int paymentPlanInterestPercent = 10;
	public int debtInterestPercent = 5;

	public boolean includeInventory = true;
	public boolean includeEnderChest = true;
	public boolean includeNearbyChests = false;
	public int nearbyChestRadius = 8;
	public boolean includeLinkedChests = true;
	public boolean irsAntiGrief = true;

	public boolean taxWeapons = true;
	public boolean taxTools = true;
	public boolean taxArmor = true;
	public boolean taxMobDrops = true;
	public boolean taxNonStack64 = false;

	public List<String> exemptItems = new ArrayList<>();
	public List<String> alwaysTaxItems = new ArrayList<>();

	public TaxConfig() {
	}

	public TaxConfig copy() {
		TaxConfig out = new TaxConfig();
		out.taxRatePercent = taxRatePercent;
		out.taxIntervalDays = taxIntervalDays;
		out.onlyStack64 = onlyStack64;
		out.paymentPlanDelayDays = paymentPlanDelayDays;
		out.paymentPlanInterestPercent = paymentPlanInterestPercent;
		out.debtInterestPercent = debtInterestPercent;
		out.includeInventory = includeInventory;
		out.includeEnderChest = includeEnderChest;
		out.includeNearbyChests = includeNearbyChests;
		out.nearbyChestRadius = nearbyChestRadius;
		out.includeLinkedChests = includeLinkedChests;
		out.irsAntiGrief = irsAntiGrief;
		out.taxWeapons = taxWeapons;
		out.taxTools = taxTools;
		out.taxArmor = taxArmor;
		out.taxMobDrops = taxMobDrops;
		out.taxNonStack64 = taxNonStack64;
		out.exemptItems = exemptItems == null ? new ArrayList<>() : new ArrayList<>(exemptItems);
		out.alwaysTaxItems = alwaysTaxItems == null ? new ArrayList<>() : new ArrayList<>(alwaysTaxItems);
		return out;
	}

	// clamps numbers and drops bad item ids.
	public void normalize() {
		taxRatePercent = clamp(taxRatePercent, 0, 100);
		taxIntervalDays = clamp(taxIntervalDays, 1, 365);
		paymentPlanDelayDays = clamp(paymentPlanDelayDays, 1, 30);
		paymentPlanInterestPercent = clamp(paymentPlanInterestPercent, 0, 100);
		debtInterestPercent = clamp(debtInterestPercent, 0, 100);
		nearbyChestRadius = clamp(nearbyChestRadius, 0, 16);
		exemptItems = normalizeItemList(exemptItems);
		alwaysTaxItems = normalizeItemList(alwaysTaxItems);
	}

	public static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}

	public static String normalizeItemId(String raw) {
		if (raw == null) {
			return null;
		}
		String id = raw.trim().toLowerCase(Locale.ROOT);
		if (id.isEmpty() || !id.contains(":") || id.length() > 128) {
			return null;
		}
		Identifier parsed = Identifier.tryParse(id);
		return parsed == null ? null : parsed.toString();
	}

	public static List<String> normalizeItemList(List<String> raw) {
		Set<String> out = new LinkedHashSet<>();
		if (raw != null) {
			for (String entry : raw) {
				if (out.size() >= MAX_LIST_ENTRIES) {
					break;
				}
				for (String part : entry.split(",")) {
					String id = normalizeItemId(part);
					if (id != null) {
						out.add(id);
					}
				}
			}
		}
		return new ArrayList<>(out);
	}

	public static List<String> parseListText(String text) {
		List<String> raw = new ArrayList<>();
		if (text != null) {
			raw.add(text);
		}
		return normalizeItemList(raw);
	}

	public static String joinList(List<String> ids) {
		return ids == null ? "" : String.join(", ", ids);
	}

	public String toJson() {
		return GSON.toJson(this);
	}

	public static TaxConfig fromJson(String json) {
		TaxConfig config = null;
		if (json != null && !json.isBlank()) {
			try {
				config = GSON.fromJson(json, TaxConfig.class);
			} catch (RuntimeException ignored) {
				config = null;
			}
		}
		if (config == null) {
			config = new TaxConfig();
		}
		config.normalize();
		return config;
	}
}
