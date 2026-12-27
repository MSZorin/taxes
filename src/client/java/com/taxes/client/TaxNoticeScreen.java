package com.taxes.client;

import java.util.List;
import java.util.Locale;

import com.taxes.data.TaxNotice;
import com.taxes.net.TaxesPayloads;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

// parchment tax notice with pixel font.
public final class TaxNoticeScreen extends Screen {
	private static final int PANEL_W = 316;
	private static final int PANEL_H = 232;
	private static final int MAX_ITEM_LINES = 6;
	private static final int BACKDROP = 0x99000000;
	private static final int PAPER = 0xFFEAD9AE;
	private static final int PAPER_SHADE = 0xFFD6BE86;
	private static final int PAPER_EDGE = 0xFF4A3622;
	private static final int INK = 0xFF2A2117;
	private static final int INK_SOFT = 0xFF5A4A36;
	private static final int RED = 0xFF9B1C1C;
	private static final int GOLD = 0xFF7A5200;

	private final TaxNotice notice;
	private final String dismissalWarning;

	public TaxNoticeScreen(TaxNotice notice, String dismissalWarning) {
		super(Component.literal("Tax Notice"));
		this.notice = notice;
		this.dismissalWarning = dismissalWarning;
		// page rustle on open.
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0f, 0.9f));
	}

	private int panelX() {
		return Math.max(2, (this.width - PANEL_W) / 2);
	}

	private int panelY() {
		return Math.max(2, (this.height - PANEL_H) / 2);
	}

	private int panelW() {
		return Math.min(PANEL_W, this.width - 4);
	}

	@Override
	protected void init() {
		int x = panelX();
		int w = panelW();
		int inner = Math.max(180, w - 24);
		int okW = Math.min(60, inner / 4);
		int nahW = okW;
		int laterW = Math.max(60, inner - okW - nahW - 8);
		int total = okW + laterW + nahW + 8;
		int buttonY = panelY() + PANEL_H - 24;
		int start = x + (w - total) / 2;
		addRenderableWidget(Button.builder(Component.literal("Ok"), b -> choose(0, true))
				.bounds(start, buttonY, okW, 18).build());
		String later = "Pay Later (+" + this.notice.planInterestPercent + "%)";
		addRenderableWidget(Button.builder(Component.literal(later), b -> choose(1, false))
				.bounds(start + okW + 4, buttonY, laterW, 18).build());
		addRenderableWidget(Button.builder(Component.literal("Nah."), b -> choose(2, false))
				.bounds(start + okW + laterW + 8, buttonY, nahW, 18).build());
	}

	private void choose(int choice, boolean stamp) {
		Minecraft client = Minecraft.getInstance();
		if (stamp) {
			// anvil sound stamps the paid notice.
			client.getSoundManager().play(SimpleSoundInstance.forLocalAmbience(SoundEvents.ANVIL_LAND, 1.15f, 0.6f));
		} else {
			client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f, 1.0f));
		}
		NoticeGuard.onChoiceSent(this.notice.noticeId);
		ClientPlayNetworking.send(new TaxesPayloads.TaxChoice(this.notice.noticeId, choice));
		this.onClose();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isEscape() && this.shouldCloseOnEsc()) {
			NoticeGuard.onEscape(this.minecraft, this.notice);
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		int x = panelX();
		int y = panelY();
		int w = panelW();
		int cx = x + w / 2;
		int left = x + 12;
		int right = x + w - 12;

		g.fill(0, 0, this.width, this.height, BACKDROP);
		g.fill(x, y, x + w, y + PANEL_H, PAPER_EDGE);
		g.fill(x + 2, y + 2, x + w - 2, y + PANEL_H - 2, PAPER);
		g.fill(x + 2, y + 2, x + w - 2, y + 5, PAPER_SHADE);
		g.fill(x + 2, y + PANEL_H - 5, x + w - 2, y + PANEL_H - 2, PAPER_SHADE);

		String title = this.notice.kind == 0 ? "INTERNAL REVENUE SERVICE"
				: "INTERNAL REVENUE SERVICE - FINAL NOTICE";
		g.centeredText(this.font, styled(title, ChatFormatting.BOLD), cx, y + 8, RED);
		String subtitle = "Tax Notice " + this.notice.noticeId
				+ (this.notice.kind == 0 ? " - Assessment" : " - Overdue Balance");
		g.centeredText(this.font, subtitle, cx, y + 20, INK_SOFT);
		g.fill(left, y + 30, right, y + 31, PAPER_EDGE);

		drawItems(g, left, right, y + 35);
		g.fill(left, y + 97, right, y + 98, PAPER_EDGE);

		int row = y + 101;
		drawPair(g, left, right, row, "Taxable items on hand:", fmt(this.notice.eligibleTotal), INK, false);
		if (this.notice.kind == 0) {
			drawPair(g, left, right, row + 10, "Base tax (" + this.notice.ratePercent + "%):",
					fmt(this.notice.baseTax), INK, false);
			drawPair(g, left, right, row + 20, "Prior debt:", fmt(this.notice.priorDebt), INK, false);
			drawPair(g, left, right, row + 30, "Debt interest:", fmt(this.notice.debtInterest), INK, false);
			drawPair(g, left, right, row + 42, "TOTAL DUE:", fmt(this.notice.totalDue) + " items", RED, true);
		} else {
			drawPair(g, left, right, row + 10, "Outstanding balance:", fmt(this.notice.priorDebt), INK, false);
			drawPair(g, left, right, row + 20, "Missed deadline interest:", fmt(this.notice.debtInterest), INK, false);
			drawPair(g, left, right, row + 30, "TOTAL DUE:", fmt(this.notice.totalDue) + " items", RED, true);
			drawPair(g, left, right, row + 42, "If deferred again (+" + this.notice.planInterestPercent + "%):",
					fmt(this.notice.planInterest) + " interest", GOLD, false);
		}

		if (this.dismissalWarning != null && !this.dismissalWarning.isBlank()) {
			g.centeredText(this.font, styled(this.dismissalWarning, ChatFormatting.BOLD), cx, y + 155, RED);
		} else {
			String plan;
			if (this.notice.kind == 0) {
				plan = "Pay Later: +" + fmt(this.notice.planInterest) + " interest ("
						+ this.notice.planInterestPercent + "%), due in " + this.notice.delayDays + " days.";
			} else {
				long newBalance = this.notice.totalDue + this.notice.planInterest;
				plan = "Pay Later again: new balance " + fmt(newBalance) + " items, due in "
						+ this.notice.delayDays + " days.";
			}
			if (this.font.width(plan) > right - left) {
				plan = "Pay Later: +" + this.notice.planInterestPercent + "% interest, due in "
						+ this.notice.delayDays + " days.";
			}
			g.centeredText(this.font, plan, cx, y + 155, GOLD);
		}

		Component warning = styled(
				"WARNING: Refusing to pay is tax evasion. The IRS Wither cannot be killed and will hunt you down.",
				ChatFormatting.BOLD);
		g.textWithWordWrap(this.font, warning, left, y + 167, right - left, RED);
	}

	private void drawItems(GuiGraphicsExtractor g, int left, int right, int startY) {
		List<TaxNotice.NoticeLine> lines = this.notice.lines;
		if (lines == null || lines.isEmpty()) {
			g.text(this.font, "No taxable items found in your storage.", left, startY, INK_SOFT);
			return;
		}
		int shown = lines.size();
		int hiddenTypes = 0;
		long hiddenCount = 0L;
		if (lines.size() > MAX_ITEM_LINES) {
			shown = MAX_ITEM_LINES - 1;
			for (int i = shown; i < lines.size(); i++) {
				hiddenTypes++;
				hiddenCount += lines.get(i).count;
			}
		}
		int rowY = startY;
		for (int i = 0; i < shown; i++) {
			TaxNotice.NoticeLine line = lines.get(i);
			String count = "x " + fmt(line.count);
			g.text(this.font, displayName(line.itemId), left, rowY, INK);
			g.text(this.font, count, right - this.font.width(count), rowY, INK);
			rowY += 10;
		}
		if (hiddenTypes > 0) {
			String more = "... and " + hiddenTypes + " more item types (" + fmt(hiddenCount) + " items)";
			g.text(this.font, more, left, rowY, INK_SOFT);
		}
	}

	private void drawPair(GuiGraphicsExtractor g, int left, int right, int rowY, String label, String value,
			int color, boolean bold) {
		ChatFormatting[] formats = bold ? new ChatFormatting[] { ChatFormatting.BOLD } : new ChatFormatting[0];
		MutableComponent leftText = styled(label, formats);
		MutableComponent rightText = styled(value, formats);
		g.text(this.font, leftText, left, rowY, color);
		g.text(this.font, rightText, right - this.font.width(rightText), rowY, color);
	}

	private static MutableComponent styled(String text, ChatFormatting... formats) {
		MutableComponent component = Component.literal(text);
		if (formats.length > 0) {
			component.withStyle(formats);
		}
		return component;
	}

	private static String displayName(String itemId) {
		String name = itemId == null ? "unknown" : itemId;
		Identifier id = itemId == null ? null : Identifier.tryParse(itemId);
		if (id != null) {
			Item item = BuiltInRegistries.ITEM.getValue(id);
			if (item != null && item != Items.AIR) {
				name = Component.translatable(item.getDescriptionId()).getString();
			}
		}
		if (name.length() > 26) {
			name = name.substring(0, 24) + "..";
		}
		return name;
	}

	private static String fmt(long value) {
		return String.format(Locale.ROOT, "%,d", value);
	}
}
