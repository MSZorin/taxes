package com.taxes.data;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

// tax notice serialized to json.
public final class TaxNotice {
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

	public int kind; // kind: 0 assessment, 1 overdue.
	public long noticeId;
	public long baseTax;
	public long priorDebt;
	public long debtInterest;
	public long planInterest;
	public long totalDue;
	public int ratePercent;
	public long eligibleTotal;
	public int delayDays;
	public int planInterestPercent;
	public List<NoticeLine> lines = new ArrayList<>();

	public TaxNotice() {
	}

	public String toJson() {
		return GSON.toJson(this);
	}

	// returns null on bad json.
	public static TaxNotice fromJson(String json) {
		if (json == null || json.isBlank()) {
			return null;
		}
		try {
			TaxNotice notice = GSON.fromJson(json, TaxNotice.class);
			if (notice == null) {
				return null;
			}
			if (notice.lines == null) {
				notice.lines = new ArrayList<>();
			}
			return notice;
		} catch (RuntimeException ignored) {
			return null;
		}
	}

	public static final class NoticeLine {
		public String itemId;
		public long count;

		public NoticeLine() {
		}

		public NoticeLine(String itemId, long count) {
			this.itemId = itemId;
			this.count = count;
		}
	}
}
