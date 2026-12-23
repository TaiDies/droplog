package dev.droplog.ui;

import dev.droplog.Game;
import dev.droplog.Items;
import dev.droplog.core.Catalog;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The collection log: a tab per category, a list of sources, and a grid of items. */
public final class LogScreen extends Screen {
	private static final String[] TABS = {"Slayers", "Dungeons", "Kuudra", "Fishing", "Mining", "Farming", "Misc"};
	private static final int BAR = 18;
	private static final int TAB = 17;
	private static final int ENTRY = 11;
	private static final int CELL = 19;

	private static final int PANEL = 0xFF3E3529;
	private static final int DARK = 0xFF2E271E;
	private static final int LIGHT = 0xFF534737;
	private static final int BORDER = 0xFF1A150F;
	private static final int ORANGE = 0xFFFF981F;
	private static final int YELLOW = 0xFFFFFF00;
	private static final int GREEN = 0xFF0DC10D;
	private static final int RED = 0xFFFF2020;

	// kept while the game runs, so reopening returns to the same page
	private static String tab = "Slayers";
	private static int page;
	private static int listScroll;
	private static int gridScroll;

	private final Game game;
	private List<Catalog.Source> pages = new ArrayList<>();
	private int left;
	private int top;
	private int panelWidth;
	private int panelHeight;
	private int listWidth;

	public LogScreen(Game game) {
		super(Component.literal("Collection Log"));
		this.game = game;
	}

	@Override
	protected void init() {
		panelWidth = Math.min(420, width - 8);
		panelHeight = Math.min(260, height - 8);
		left = (width - panelWidth) / 2;
		top = (height - panelHeight) / 2;
		listWidth = Math.min(136, panelWidth / 3);
		// Hypixel's resource pack may have loaded since the icons were built
		Items.clearIcons();
		openTab(tab);
	}

	private void openTab(String name) {
		if (!name.equals(tab)) {
			page = 0;
			listScroll = 0;
			gridScroll = 0;
		}
		tab = name;
		pages = game.catalog.log().stream().filter(source -> source.tab().equals(name)).toList();
		page = Math.clamp(page, 0, Math.max(0, pages.size() - 1));
	}

	private int obtained(List<String> items) {
		int have = 0;
		for (String item : items) {
			if (game.progress().count(item) > 0) {
				have++;
			}
		}
		return have;
	}

	private int totalObtained() {
		int have = 0;
		for (String item : game.progress().counts.keySet()) {
			if (game.catalog.inLog(item)) {
				have++;
			}
		}
		return have;
	}

	private int bodyTop() {
		return top + BAR + TAB + 2;
	}

	private int bodyBottom() {
		return top + panelHeight - 4;
	}

	private int gridLeft() {
		return left + listWidth + 10;
	}

	private int gridTop() {
		return bodyTop() + 40;
	}

	private int gridBottom() {
		return bodyBottom() - 14;
	}

	private int columns() {
		return Math.max(1, (left + panelWidth - 10 - gridLeft()) / CELL);
	}

	private int maxListScroll() {
		return Math.max(0, pages.size() * ENTRY - (bodyBottom() - bodyTop() - 4));
	}

	private int maxGridScroll() {
		if (pages.isEmpty()) {
			return 0;
		}
		int rows = (pages.get(page).items().size() + columns() - 1) / columns();
		return Math.max(0, rows * CELL - (gridBottom() - gridTop()));
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		extractTransparentBackground(g);
		g.fill(left, top, left + panelWidth, top + panelHeight, PANEL);
		g.outline(left, top, panelWidth, panelHeight, BORDER);
		g.outline(left + 1, top + 1, panelWidth - 2, panelHeight - 2, LIGHT);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		drawBar(g, mouseX, mouseY);
		drawTabs(g, mouseX, mouseY);
		drawList(g, mouseX, mouseY);
		String hovered = drawPage(g, mouseX, mouseY);
		if (hovered != null) {
			g.setComponentTooltipForNextFrame(font, tooltip(hovered), mouseX, mouseY);
		}
	}

	private void drawBar(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		String profile = game.settings.profile;
		g.text(font, profile.substring(0, 1).toUpperCase(Locale.ROOT) + profile.substring(1),
				left + 6, top + 6, 0xFF9A8F7A);
		g.centeredText(font, "Collection Log - " + totalObtained() + "/" + game.catalog.logSize(),
				left + panelWidth / 2, top + 6, ORANGE);
		int doneX = left + panelWidth - 48;
		boolean done = Draw.inside(mouseX, mouseY, doneX, top + 3, 30, 13);
		g.fill(doneX, top + 3, doneX + 30, top + 16, done ? LIGHT : DARK);
		g.outline(doneX, top + 3, 30, 13, BORDER);
		g.centeredText(font, "Done", doneX + 15, top + 6, YELLOW);
		boolean close = Draw.inside(mouseX, mouseY, left + panelWidth - 15, top + 3, 12, 13);
		g.centeredText(font, "✕", left + panelWidth - 9, top + 6, close ? 0xFFFFFFFF : ORANGE);
	}

	private void drawTabs(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int y = top + BAR;
		for (int i = 0; i < TABS.length; i++) {
			int x = tabLeft(i);
			int tabWidth = tabLeft(i + 1) - x - 1;
			boolean selected = TABS[i].equals(tab);
			boolean hover = Draw.inside(mouseX, mouseY, x, y, tabWidth, TAB);
			g.fill(x, y, x + tabWidth, y + TAB, selected ? LIGHT : hover ? 0xFF483E30 : DARK);
			g.outline(x, y, tabWidth, TAB, BORDER);
			g.centeredText(font, Draw.trim(font, TABS[i], tabWidth - 2), x + tabWidth / 2, y + 5, ORANGE);
		}
	}

	private int tabLeft(int index) {
		return left + 3 + (panelWidth - 6) * index / TABS.length;
	}

	private void drawList(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int x = left + 4;
		g.fill(x, bodyTop(), x + listWidth, bodyBottom(), DARK);
		g.outline(x, bodyTop(), listWidth, bodyBottom() - bodyTop(), BORDER);
		g.enableScissor(x + 1, bodyTop() + 1, x + listWidth - 1, bodyBottom() - 1);
		int y = bodyTop() + 2 - listScroll;
		for (int i = 0; i < pages.size(); i++) {
			Catalog.Source source = pages.get(i);
			if (i == page) {
				g.fill(x + 1, y, x + listWidth - 1, y + ENTRY, LIGHT);
			} else if (Draw.inside(mouseX, mouseY, x, y, listWidth, ENTRY)) {
				g.fill(x + 1, y, x + listWidth - 1, y + ENTRY, 0xFF3F362A);
			}
			boolean complete = obtained(source.items()) == source.items().size();
			g.text(font, Draw.trim(font, source.source(), listWidth - 8), x + 4, y + 2, complete ? GREEN : ORANGE);
			y += ENTRY;
		}
		g.disableScissor();
	}

	/** @return the item under the mouse, or null */
	private String drawPage(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		if (pages.isEmpty()) {
			return null;
		}
		Catalog.Source source = pages.get(page);
		int x = gridLeft();
		int y = bodyTop();
		g.text(font, "§l" + source.source(), x, y + 4, ORANGE);
		int have = obtained(source.items());
		int total = source.items().size();
		String label = "Obtained: ";
		g.text(font, label, x, y + 16, ORANGE);
		g.text(font, have + "/" + total, x + font.width(label), y + 16,
				have == 0 ? RED : have == total ? GREEN : YELLOW);
		if (!tab.equals("Misc") && !tab.equals("Farming")) {
			String kills = tab.equals("Fishing") ? "Catches: " : "Kills: ";
			g.text(font, kills, x, y + 27, ORANGE);
			g.text(font, String.valueOf(game.progress().killCount(source.key())), x + font.width(kills), y + 27,
					0xFFFFFFFF);
		}
		g.fill(x, gridTop() - 3, left + panelWidth - 8, gridTop() - 2, BORDER);

		String hovered = null;
		int columns = columns();
		g.enableScissor(x, gridTop(), x + columns * CELL, gridBottom());
		List<int[]> missing = new ArrayList<>();
		List<int[]> counted = new ArrayList<>();
		for (int i = 0; i < source.items().size(); i++) {
			int cellX = x + i % columns * CELL;
			int cellY = gridTop() + i / columns * CELL - gridScroll;
			if (cellY + CELL <= gridTop() || cellY >= gridBottom()) {
				continue;
			}
			String item = source.items().get(i);
			if (Draw.inside(mouseX, mouseY, cellX, cellY, CELL, CELL)
					&& mouseY >= gridTop() && mouseY < gridBottom()) {
				g.fill(cellX, cellY, cellX + CELL - 1, cellY + CELL - 1, LIGHT);
				hovered = item;
			}
			g.item(Items.icon(game.catalog, item), cellX + 1, cellY + 1);
			int count = game.progress().count(item);
			if (count == 0) {
				missing.add(new int[]{cellX, cellY});
			} else if (count > 1) {
				counted.add(new int[]{cellX, cellY, count});
			}
		}
		// drawn in a layer above the icons
		g.nextStratum();
		for (int[] cell : missing) {
			g.fill(cell[0], cell[1], cell[0] + CELL - 1, cell[1] + CELL - 1, 0xC03E3529);
		}
		for (int[] cell : counted) {
			g.text(font, shortCount(cell[2]), cell[0], cell[1], YELLOW);
		}
		g.disableScissor();

		int max = maxGridScroll();
		if (max > 0) {
			int track = gridBottom() - gridTop();
			int thumb = Math.max(12, track * track / (track + max));
			int at = gridTop() + (track - thumb) * gridScroll / max;
			g.fill(left + panelWidth - 7, gridTop(), left + panelWidth - 4, gridBottom(), DARK);
			g.fill(left + panelWidth - 7, at, left + panelWidth - 4, at + thumb, LIGHT);
		}
		g.text(font, "Left click +1   Right click -1", x, bodyBottom() - 10, 0xFF9A8F7A);
		return hovered;
	}

	private static String shortCount(int count) {
		return count < 10_000 ? String.valueOf(count) : count / 1000 + "k";
	}

	private List<Component> tooltip(String id) {
		Catalog.Item item = game.catalog.item(id);
		int count = game.progress().count(id);
		List<Component> text = new ArrayList<>();
		text.add(Component.literal(item.name()).withColor(Draw.rarity(item.color())));
		text.add(Component.literal(count == 0 ? "§cNot obtained" : "§aObtained: §f" + count));
		return text;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		if (event.button() == 0) {
			if (Draw.inside(mx, my, left + panelWidth - 48, top + 3, 45, 13)) {
				onClose();
				return true;
			}
			for (int i = 0; i < TABS.length; i++) {
				if (Draw.inside(mx, my, tabLeft(i), top + BAR, tabLeft(i + 1) - tabLeft(i), TAB)) {
					openTab(TABS[i]);
					return true;
				}
			}
			if (Draw.inside(mx, my, left + 4, bodyTop(), listWidth, bodyBottom() - bodyTop())) {
				int index = (int) (my - bodyTop() - 2 + listScroll) / ENTRY;
				if (index >= 0 && index < pages.size()) {
					page = index;
					gridScroll = 0;
				}
				return true;
			}
		}
		String item = itemAt(mx, my);
		if (item != null && (event.button() == 0 || event.button() == 1)) {
			game.progress().add(item, event.button() == 0 ? 1 : -1);
			game.save();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	private String itemAt(double mx, double my) {
		if (pages.isEmpty() || mx < gridLeft() || mx >= gridLeft() + columns() * CELL
				|| my < gridTop() || my >= gridBottom()) {
			return null;
		}
		int index = (int) (my - gridTop() + gridScroll) / CELL * columns() + (int) (mx - gridLeft()) / CELL;
		List<String> items = pages.get(page).items();
		return index < items.size() ? items.get(index) : null;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (x < left + listWidth + 4) {
			listScroll = Math.clamp(listScroll - (int) Math.round(scrollY * ENTRY * 2), 0, maxListScroll());
		} else {
			gridScroll = Math.clamp(gridScroll - (int) Math.round(scrollY * CELL), 0, maxGridScroll());
		}
		return true;
	}

	@Override
	public void onClose() {
		game.save();
		super.onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
