package com.taxes.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

class TaxDataTest {
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

	@Test
	void noticeJsonRoundTripKeepsItemLines() {
		TaxNotice notice = new TaxNotice();
		notice.kind = 0;
		notice.noticeId = 42L;
		notice.baseTax = 250L;
		notice.priorDebt = 10L;
		notice.debtInterest = 1L;
		notice.totalDue = 261L;
		notice.ratePercent = 25;
		notice.eligibleTotal = 1000L;
		notice.delayDays = 2;
		notice.planInterestPercent = 10;
		notice.lines.add(new TaxNotice.NoticeLine("minecraft:cobblestone", 640L));
		notice.lines.add(new TaxNotice.NoticeLine("minecraft:oak_log", 360L));

		TaxNotice back = TaxNotice.fromJson(notice.toJson());
		assertNotNull(back);
		assertEquals(0, back.kind);
		assertEquals(42L, back.noticeId);
		assertEquals(250L, back.baseTax);
		assertEquals(10L, back.priorDebt);
		assertEquals(1L, back.debtInterest);
		assertEquals(261L, back.totalDue);
		assertEquals(25, back.ratePercent);
		assertEquals(1000L, back.eligibleTotal);
		assertEquals(2, back.lines.size());
		assertEquals("minecraft:cobblestone", back.lines.get(0).itemId);
		assertEquals(640L, back.lines.get(0).count);
		assertEquals("minecraft:oak_log", back.lines.get(1).itemId);
		assertEquals(360L, back.lines.get(1).count);
	}

	@Test
	void malformedNoticeJsonReturnsNull() {
		assertNull(TaxNotice.fromJson(null));
		assertNull(TaxNotice.fromJson(""));
		assertNull(TaxNotice.fromJson("{ nope"));
		assertNull(TaxNotice.fromJson("null"));
		TaxNotice noLines = TaxNotice.fromJson("{\"noticeId\": 5}");
		assertNotNull(noLines);
		assertTrue(noLines.lines.isEmpty());
	}

	@Test
	void stateSanitizeRepairsNullFields() {
		PlayerTaxState state = new PlayerTaxState();
		state.name = null;
		state.pendingNoticeJson = null;
		state.irsWitherUuid = null;
		state.linkedChests = null;
		state.sanitize();
		assertEquals("", state.name);
		assertEquals("", state.pendingNoticeJson);
		assertEquals("", state.irsWitherUuid);
		assertNotNull(state.linkedChests);
		assertTrue(state.linkedChests.isEmpty());
	}

	@Test
	void worldDataJsonRoundTripAndSanitize() {
		TaxWorldData data = new TaxWorldData();
		data.nextNoticeId = 9L;
		PlayerTaxState state = new PlayerTaxState();
		state.name = "tester";
		state.debt = 120L;
		state.nextTaxDay = 30L;
		state.deferredActive = true;
		state.deferredDueTime = 96000L;
		state.pendingNoticeId = 8L;
		state.pendingDeferred = true;
		state.pendingTotalDue = 120L;
		state.pendingNoticeJson = "{\"noticeId\":8}";
		state.evading = true;
		state.linkedChests.add(new PlayerTaxState.LinkedChest("minecraft:overworld", 1, 64, -3));
		data.players.put("uuid-one", state);

		TaxWorldData back = GSON.fromJson(GSON.toJson(data), TaxWorldData.class);
		assertNotNull(back);
		back.sanitize();
		assertEquals(9L, back.nextNoticeId);
		PlayerTaxState loaded = back.players.get("uuid-one");
		assertNotNull(loaded);
		assertEquals("tester", loaded.name);
		assertEquals(120L, loaded.debt);
		assertEquals(30L, loaded.nextTaxDay);
		assertTrue(loaded.deferredActive);
		assertEquals(96000L, loaded.deferredDueTime);
		assertEquals(8L, loaded.pendingNoticeId);
		assertTrue(loaded.pendingDeferred);
		assertEquals(120L, loaded.pendingTotalDue);
		assertTrue(loaded.evading);
		assertEquals(1, loaded.linkedChests.size());
		assertTrue(loaded.linkedChests.get(0).matches("minecraft:overworld", 1, 64, -3));
		assertFalse(loaded.linkedChests.get(0).matches("minecraft:the_nether", 1, 64, -3));

		loaded.linkedChests.add(null);
		loaded.linkedChests.add(new PlayerTaxState.LinkedChest(null, 0, 0, 0));
		back.sanitize();
		assertEquals(1, loaded.linkedChests.size());
		assertEquals(9L, back.nextNoticeId);
		back.nextNoticeId = -5L;
		back.sanitize();
		assertEquals(1L, back.nextNoticeId);
	}

	@Test
	void worldDataSanitizeDropsBrokenPlayersAndFixesNullCollections() {
		TaxWorldData data = new TaxWorldData();
		data.players = null;
		data.sanitize();
		assertNotNull(data.players);
		data.players.put("bad", null);
		data.players.put("good", new PlayerTaxState());
		data.sanitize();
		assertFalse(data.players.containsKey("bad"));
		assertTrue(data.players.containsKey("good"));
	}
}
