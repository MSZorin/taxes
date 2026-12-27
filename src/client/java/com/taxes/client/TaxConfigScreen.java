package com.taxes.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import com.taxes.config.TaxConfig;
import com.taxes.net.TaxesPayloads;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

// config screen: rates, storage, categories.
public final class TaxConfigScreen extends Screen {
	private static final int PANEL_W = 330;
	private static final int PANEL_H = 216;
	private static final int ROW_H = 18;
	private static final int TOGGLE_H = 16;
	private static final int EXEMPT_LABEL_DY = 125;
	private static final int EXEMPT_BOX_DY = 135;
	private static final int ALWAYS_LABEL_DY = 157;
	private static final int ALWAYS_BOX_DY = 167;

	private static final String[] TAB_NAMES = { "Rates", "Storage", "Categories" };
	private static final int[] RATE_OPTIONS = { 0, 5, 10, 15, 20, 25, 30, 40, 50, 75, 100 };
	private static final int[] INTERVAL_OPTIONS = { 1, 2, 3, 5, 7, 10, 14, 20, 30, 60 };
	private static final int[] DELAY_OPTIONS = { 1, 2, 3, 4, 5, 7, 10, 14 };
	private static final int[] PLAN_OPTIONS = { 0, 5, 10, 15, 20, 25, 50, 75, 100 };
	private static final int[] DEBT_OPTIONS = { 0, 2, 5, 10, 15, 20, 30, 50 };
	private static final int[] RADIUS_OPTIONS = { 4, 6, 8, 10, 12, 16 };

	private static final int BACKDROP = 0x99000000;
	private static final int PAPER = 0xFFEAD9AE;
	private static final int PAPER_SHADE = 0xFFD6BE86;
	private static final int PAPER_EDGE = 0xFF4A3622;
	private static final int INK_SOFT = 0xFF5A4A36;
	private static final int RED = 0xFF9B1C1C;

	private TaxConfig draft;
	private final boolean editable;
	private int page;
	private EditBox exemptBox;
	private EditBox alwaysBox;

	public TaxConfigScreen(String json, boolean editable) {
		super(Component.literal("Taxes Config"));
		this.draft = TaxConfig.fromJson(json);
		this.editable = editable;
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

	private int contentW() {
		return Math.min(310, panelW() - 16);
	}

	private int contentX() {
		return panelX() + (panelW() - contentW()) / 2;
	}

	@Override
	protected void init() {
		int x = contentX();
		int w = contentW();
		int top = panelY();
		this.exemptBox = null;
		this.alwaysBox = null;

		int gap = 5;
		int tabW = (w - gap * 2) / 3;
		int tabY = top + 18;
		for (int i = 0; i < TAB_NAMES.length; i++) {
			final int target = i;
			String label = (this.page == i ? "> " : "") + TAB_NAMES[i] + (this.page == i ? " <" : "");
			addRenderableWidget(Button.builder(Component.literal(label), b -> openPage(target))
					.bounds(x + i * (tabW + gap), tabY, tabW, 16).build());
		}

		if (this.page == 0) {
			int y = top + 42;
			addIntCycle(x, y, w, "Tax Rate", this.draft.taxRatePercent, "%", RATE_OPTIONS,
					value -> this.draft.taxRatePercent = value);
			y += 22;
			addIntCycle(x, y, w, "Tax Interval", this.draft.taxIntervalDays, " days", INTERVAL_OPTIONS,
					value -> this.draft.taxIntervalDays = value);
			y += 22;
			addToggle(x, y, w, "Only Stack-64 Items", this.draft.onlyStack64, ROW_H,
					value -> this.draft.onlyStack64 = value);
			y += 22;
			addIntCycle(x, y, w, "Pay Later Delay", this.draft.paymentPlanDelayDays, " days", DELAY_OPTIONS,
					value -> this.draft.paymentPlanDelayDays = value);
			y += 22;
			addIntCycle(x, y, w, "Pay Later Interest", this.draft.paymentPlanInterestPercent, "%", PLAN_OPTIONS,
					value -> this.draft.paymentPlanInterestPercent = value);
			y += 22;
			addIntCycle(x, y, w, "Debt Interest", this.draft.debtInterestPercent, "%", DEBT_OPTIONS,
					value -> this.draft.debtInterestPercent = value);
		} else if (this.page == 1) {
			int y = top + 42;
			addToggle(x, y, w, "Tax Player Inventory", this.draft.includeInventory, ROW_H,
					value -> this.draft.includeInventory = value);
			y += 22;
			addToggle(x, y, w, "Tax Ender Chest", this.draft.includeEnderChest, ROW_H,
					value -> this.draft.includeEnderChest = value);
			y += 22;
			addToggle(x, y, w, "Tax Nearby Chests", this.draft.includeNearbyChests, ROW_H,
					value -> this.draft.includeNearbyChests = value);
			y += 22;
			addIntCycle(x, y, w, "Nearby Chest Radius", this.draft.nearbyChestRadius, " blocks", RADIUS_OPTIONS,
					value -> this.draft.nearbyChestRadius = value);
			y += 22;
			addToggle(x, y, w, "Tax Linked Chests", this.draft.includeLinkedChests, ROW_H,
					value -> this.draft.includeLinkedChests = value);
			y += 22;
			addToggle(x, y, w, "IRS Anti-Grief", this.draft.irsAntiGrief, ROW_H,
					value -> this.draft.irsAntiGrief = value);
		} else {
			int y = top + 42;
			addToggle(x, y, w, "Tax Weapons", this.draft.taxWeapons, TOGGLE_H, value -> this.draft.taxWeapons = value);
			y += 16;
			addToggle(x, y, w, "Tax Tools", this.draft.taxTools, TOGGLE_H, value -> this.draft.taxTools = value);
			y += 16;
			addToggle(x, y, w, "Tax Armor", this.draft.taxArmor, TOGGLE_H, value -> this.draft.taxArmor = value);
			y += 16;
			addToggle(x, y, w, "Tax Mob Drops", this.draft.taxMobDrops, TOGGLE_H,
					value -> this.draft.taxMobDrops = value);
			y += 16;
			addToggle(x, y, w, "Tax Non-64-Stackables (Stack-64 off)", this.draft.taxNonStack64, TOGGLE_H,
					value -> this.draft.taxNonStack64 = value);

			this.exemptBox = new EditBox(this.font, x, top + EXEMPT_BOX_DY, w, 18,
					Component.literal("Exempt items"));
			this.exemptBox.setMaxLength(8192);
			this.exemptBox.setValue(TaxConfig.joinList(this.draft.exemptItems));
			this.exemptBox.setHint(Component.literal("minecraft:diamond, minecraft:emerald"));
			this.exemptBox.setResponder(text -> this.draft.exemptItems = TaxConfig.parseListText(text));
			this.exemptBox.setEditable(this.editable);
			addRenderableWidget(this.exemptBox);

			this.alwaysBox = new EditBox(this.font, x, top + ALWAYS_BOX_DY, w, 18,
					Component.literal("Always-tax items"));
			this.alwaysBox.setMaxLength(8192);
			this.alwaysBox.setValue(TaxConfig.joinList(this.draft.alwaysTaxItems));
			this.alwaysBox.setHint(Component.literal("minecraft:diamond_sword, minecraft:golden_apple"));
			this.alwaysBox.setResponder(text -> this.draft.alwaysTaxItems = TaxConfig.parseListText(text));
			this.alwaysBox.setEditable(this.editable);
			addRenderableWidget(this.alwaysBox);
		}

		int footerY = top + PANEL_H - 24;
		if (this.editable) {
			int bw = (w - 10) / 3;
			addRenderableWidget(Button.builder(Component.literal("Save"), b -> save())
					.bounds(x, footerY, bw, 18).build());
			addRenderableWidget(Button.builder(Component.literal("Reset Defaults"), b -> resetDefaults())
					.bounds(x + bw + 5, footerY, bw, 18).build());
			addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> this.onClose())
					.bounds(x + (bw + 5) * 2, footerY, bw, 18).build());
		} else {
			addRenderableWidget(Button.builder(Component.literal("Close"), b -> this.onClose())
					.bounds(x + (w - 120) / 2, footerY, 120, 18).build());
		}
	}

	private void openPage(int target) {
		if (this.page == target) {
			return;
		}
		this.page = target;
		this.rebuild();
	}

	private void rebuild() {
		this.rebuildWidgets();
	}

	private void save() {
		this.draft.normalize();
		ClientPlayNetworking.send(new TaxesPayloads.SaveConfig(this.draft.toJson()));
		this.onClose();
	}

	private void resetDefaults() {
		this.draft = new TaxConfig();
		this.rebuild();
	}

	private void addIntCycle(int x, int y, int w, String label, int current, String suffix, int[] base,
			IntConsumer setter) {
		List<Integer> options = new ArrayList<>();
		for (int value : base) {
			options.add(value);
		}
		if (!options.contains(current)) {
			options.add(current);
		}
		options.sort(Integer::compareTo);
		CycleButton<Integer> button = CycleButton
				.builder(value -> Component.literal(label + ": " + value + suffix), current)
				.withValues(options)
				.displayOnlyValue()
				.create(x, y, w, ROW_H, Component.literal(label), (btn, value) -> setter.accept(value));
		button.active = this.editable;
		addRenderableWidget(button);
	}

	private void addToggle(int x, int y, int w, String label, boolean current, int height, Consumer<Boolean> setter) {
		CycleButton<Boolean> button = CycleButton.onOffBuilder(current)
				.create(x, y, w, height, Component.literal(label), (btn, value) -> setter.accept(value));
		button.active = this.editable;
		addRenderableWidget(button);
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
		g.fill(0, 0, this.width, this.height, BACKDROP);
		g.fill(x, y, x + w, y + PANEL_H, PAPER_EDGE);
		g.fill(x + 2, y + 2, x + w - 2, y + PANEL_H - 2, PAPER);
		g.fill(x + 2, y + 2, x + w - 2, y + 5, PAPER_SHADE);
		g.fill(x + 2, y + PANEL_H - 5, x + w - 2, y + PANEL_H - 2, PAPER_SHADE);

		String title = this.editable ? "Taxes Config" : "Taxes Config (read-only)";
		g.centeredText(this.font, title, x + w / 2, y + 6, RED);
		if (this.page == 2) {
			int contentX = contentX();
			g.text(this.font, "Exempt items (comma-separated ids):", contentX, y + EXEMPT_LABEL_DY, INK_SOFT);
			g.text(this.font, "Always-tax items (comma-separated ids):", contentX, y + ALWAYS_LABEL_DY, INK_SOFT);
		}
	}
}
