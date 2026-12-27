package com.taxes.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class TaxConfigTest {
	@Test
	void defaultsMatchTheDocumentedRules() {
		TaxConfig config = new TaxConfig();
		assertEquals(25, config.taxRatePercent);
		assertEquals(10, config.taxIntervalDays);
		assertTrue(config.onlyStack64);
		assertEquals(2, config.paymentPlanDelayDays);
		assertEquals(10, config.paymentPlanInterestPercent);
		assertEquals(5, config.debtInterestPercent);
		assertTrue(config.includeInventory);
		assertTrue(config.includeEnderChest);
		assertFalse(config.includeNearbyChests);
		assertEquals(8, config.nearbyChestRadius);
		assertTrue(config.includeLinkedChests);
		assertTrue(config.irsAntiGrief);
		assertTrue(config.exemptItems.isEmpty());
		assertTrue(config.alwaysTaxItems.isEmpty());
	}

	@Test
	void normalizeClampsNumbersAndLists() {
		TaxConfig config = new TaxConfig();
		config.taxRatePercent = 250;
		config.taxIntervalDays = 0;
		config.paymentPlanDelayDays = 99;
		config.paymentPlanInterestPercent = -4;
		config.debtInterestPercent = 1000;
		config.nearbyChestRadius = 50;
		config.exemptItems = new java.util.ArrayList<>(List.of("Minecraft:Diamond", "bad", "minecraft:diamond",
				"minecraft:emerald"));
		config.alwaysTaxItems = new java.util.ArrayList<>(List.of("minecraft:golden_apple"));
		config.normalize();
		assertEquals(100, config.taxRatePercent);
		assertEquals(1, config.taxIntervalDays);
		assertEquals(30, config.paymentPlanDelayDays);
		assertEquals(0, config.paymentPlanInterestPercent);
		assertEquals(100, config.debtInterestPercent);
		assertEquals(16, config.nearbyChestRadius);
		assertEquals(List.of("minecraft:diamond", "minecraft:emerald"), config.exemptItems);
		assertEquals(List.of("minecraft:golden_apple"), config.alwaysTaxItems);
	}

	@Test
	void listTextParsingAndJoiningRoundTrips() {
		List<String> parsed = TaxConfig.parseListText(" minecraft:iron_ingot, minecraft:gold_ingot ,, weird ");
		assertEquals(List.of("minecraft:iron_ingot", "minecraft:gold_ingot"), parsed);
		assertEquals("minecraft:iron_ingot, minecraft:gold_ingot", TaxConfig.joinList(parsed));
		assertEquals("", TaxConfig.joinList(null));
	}

	@Test
	void jsonRoundTripKeepsValues() {
		TaxConfig config = new TaxConfig();
		config.taxRatePercent = 40;
		config.taxIntervalDays = 7;
		config.onlyStack64 = false;
		config.includeNearbyChests = true;
		config.nearbyChestRadius = 12;
		config.irsAntiGrief = false;
		config.taxMobDrops = false;
		config.exemptItems = List.of("minecraft:diamond");
		config.alwaysTaxItems = List.of("minecraft:golden_apple");
		TaxConfig back = TaxConfig.fromJson(config.toJson());
		assertEquals(40, back.taxRatePercent);
		assertEquals(7, back.taxIntervalDays);
		assertFalse(back.onlyStack64);
		assertTrue(back.includeNearbyChests);
		assertEquals(12, back.nearbyChestRadius);
		assertFalse(back.irsAntiGrief);
		assertFalse(back.taxMobDrops);
		assertEquals(List.of("minecraft:diamond"), back.exemptItems);
		assertEquals(List.of("minecraft:golden_apple"), back.alwaysTaxItems);
	}

	@Test
	void brokenJsonFallsBackToDefaults() {
		TaxConfig broken = TaxConfig.fromJson("{ not valid json");
		assertEquals(25, broken.taxRatePercent);
		assertEquals(10, broken.taxIntervalDays);
		TaxConfig blank = TaxConfig.fromJson("  ");
		assertEquals(25, blank.taxRatePercent);
		// missing fields fill from initializers.
		TaxConfig partial = TaxConfig.fromJson("{\"taxRatePercent\": 33}");
		assertEquals(33, partial.taxRatePercent);
		assertEquals(10, partial.taxIntervalDays);
		assertTrue(partial.onlyStack64);
	}
}
