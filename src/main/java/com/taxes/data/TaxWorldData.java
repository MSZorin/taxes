package com.taxes.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

// root of state.json.
public final class TaxWorldData {
	public Map<String, PlayerTaxState> players = new LinkedHashMap<>();
	public long nextNoticeId = 1L;

	public TaxWorldData() {
	}

	// drops broken entries.
	public void sanitize() {
		if (players == null) {
			players = new LinkedHashMap<>();
		}
		Map<String, PlayerTaxState> clean = new LinkedHashMap<>();
		for (Map.Entry<String, PlayerTaxState> entry : players.entrySet()) {
			if (entry.getKey() == null || entry.getValue() == null) {
				continue;
			}
			PlayerTaxState state = entry.getValue();
			state.sanitize();
			clean.put(entry.getKey(), state);
		}
		players = clean;
		if (nextNoticeId < 1L) {
			nextNoticeId = 1L;
		}
	}
}
