package com.taxes.client;

import com.taxes.data.TaxNotice;
import com.taxes.net.TaxesPayloads;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import net.minecraft.client.Minecraft;

// tracks esc dismissals and reopens notice.
public final class NoticeGuard {
	public static final int MAX_DISMISSALS = 3;
	private static final int BASE_DELAY_TICKS = 40;
	private static final int STEP_DELAY_TICKS = 20;

	private static long trackedNoticeId;
	private static int dismissals;
	private static String warning;
	private static TaxNotice pendingReopen;
	private static int reopenTicks;

	private NoticeGuard() {
	}

	public static void onNoticeReceived(TaxNotice notice) {
		if (notice == null) {
			return;
		}
		if (notice.noticeId != trackedNoticeId) {
			trackedNoticeId = notice.noticeId;
			dismissals = 0;
			warning = null;
			pendingReopen = null;
			reopenTicks = 0;
		}
		Minecraft.getInstance().setScreenAndShow(new TaxNoticeScreen(notice, warning));
	}

	public static void onChoiceSent(long noticeId) {
		trackedNoticeId = noticeId;
		dismissals = 0;
		warning = null;
		pendingReopen = null;
		reopenTicks = 0;
	}

	// esc schedules reopen; last strike forces nah.
	public static void onEscape(Minecraft client, TaxNotice notice) {
		if (client == null || notice == null) {
			return;
		}
		dismissals++;
		client.gui.setScreen(null);
		if (dismissals >= MAX_DISMISSALS) {
			reset();
			trackedNoticeId = notice.noticeId;
			ClientPlayNetworking.send(new TaxesPayloads.TaxChoice(notice.noticeId, 2));
			return;
		}
		int delay = BASE_DELAY_TICKS + STEP_DELAY_TICKS * dismissals;
		warning = dismissals == 1
				? "Dismissed. Reopening in " + (delay / 20) + "s."
				: "Final warning. Dismiss again to evade.";
		pendingReopen = notice;
		reopenTicks = delay;
	}

	public static void tick(Minecraft client) {
		if (reopenTicks <= 0) {
			return;
		}
		reopenTicks--;
		if (reopenTicks > 0) {
			return;
		}
		TaxNotice notice = pendingReopen;
		pendingReopen = null;
		if (notice != null && client.player != null) {
			client.setScreenAndShow(new TaxNoticeScreen(notice, warning));
		}
	}

	public static void onServerClosedNotice(Minecraft client) {
		if (client != null && client.gui.screen() instanceof TaxNoticeScreen) {
			client.gui.setScreen(null);
		}
		reset();
	}

	public static void reset() {
		trackedNoticeId = 0L;
		dismissals = 0;
		warning = null;
		pendingReopen = null;
		reopenTicks = 0;
	}
}
