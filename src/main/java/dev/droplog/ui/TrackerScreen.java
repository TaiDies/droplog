package dev.droplog.ui;

import dev.droplog.Game;
import dev.droplog.core.Catalog;
import dev.droplog.core.Progress;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The full drop tracker: categories on the left, every drop with its chance on the right. */
public final class TrackerScreen extends Screen {
	private static final int ROW = 11;
	private static final int HEADER = 13;
	private static final int SIDE = 104;
	private static final String[] CATEGORIES = {"All", "Slayers", "Dungeons", "Kuudra", "Fishing", "Mining", "Misc"};
	private static final String[] FILTERS = {"All", "Missing", "Dropped"};
	private static final String[] SORTS = {"Sheet order", "Rarest first"};
	private static final String[] SHORT_SORTS = {"Sheet", "Rarest"};
	private static final DateTimeFormatter DATE =
			DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ROOT).withZone(ZoneId.systemDefault());

	/** A line of the list: a group header or a drop. */
	private record Line(String group, Catalog.Entry entry) {
		int height() {
			return entry == null ? HEADER : ROW;
		}
	}

	// kept while the game runs, so reopening returns to the same place
	private static String category = "All";
	private static int filter;
	private static int sort;
	private static String query = "";
	private static final Set<String> COLLAPSED = new HashSet<>();
	private static int scroll;

	private final Game game;
	private final List<Line> lines = new ArrayList<>();
	private int left;
	private int top;
	private int panelWidth;
	private int panelHeight;
	private int listTop;
	private int listBottom;

	public TrackerScreen(Game game) {
		super(Component.literal("SkyBlock Drop Tracker"));
		this.game = game;
	}

	@Override
	protected void init() {
		panelWidth = Math.min(460, width - 8);
		panelHeight = Math.min(300, height - 8);
		left = (width - panelWidth) / 2;
		top = (height - panelHeight) / 2;
		listTop = top + 44;
		listBottom = top + panelHeight - 14;

		EditBox search = new EditBox(font, left + SIDE + 6, top + 28, searchWidth(), 13, Component.literal("Search"));
		search.setHint(Component.literal("Search drops..."));
		search.setMaxLength(40);
		search.setValue(query);
		search.setResponder(value -> {
			query = value;
			scroll = 0;
			rebuild();
		});
		addRenderableWidget(search);
		rebuild();
	}

	/** Shorter labels where the full ones would run into the search box. */
	private String[] sorts() {
		return panelWidth < 450 ? SHORT_SORTS : SORTS;
	}

	private int searchWidth() {
		return Math.max(50, panelWidth - SIDE - 12 - buttonsWidth());
	}

	private int buttonsWidth() {
		int total = 8;
		for (String label : FILTERS) {
			total += font.width(label) + 10;
		}
		for (String label : sorts()) {
			total += font.width(label) + 10;
		}
		return total;
	}

	private void rebuild() {
		lines.clear();
		String wanted = query.toLowerCase(Locale.ROOT).trim();
		List<String> groups = new ArrayList<>();
		for (Catalog.Entry entry : game.catalog.tracker()) {
			String group = Draw.path(entry);
			if (!groups.contains(group)) {
				groups.add(group);
			}
		}
		for (String group : groups) {
			List<Catalog.Entry> entries = new ArrayList<>();
			for (Catalog.Entry entry : game.catalog.tracker()) {
				boolean has = game.progress().has(entry.id());
				if (Draw.path(entry).equals(group)
						&& (category.equals("All") || category.equals(entry.category()))
						&& (filter == 0 || (filter == 2) == has)
						&& (wanted.isEmpty() || entry.name().toLowerCase(Locale.ROOT).contains(wanted)
						|| group.toLowerCase(Locale.ROOT).contains(wanted))) {
					entries.add(entry);
				}
			}
			if (entries.isEmpty()) {
				continue;
			}
			if (sort == 1) {
				entries.sort(Comparator.comparingDouble(TrackerScreen::percent));
			}
			lines.add(new Line(group, null));
			if (!COLLAPSED.contains(group)) {
				entries.forEach(entry -> lines.add(new Line(group, entry)));
			}
		}
		scroll = Math.clamp(scroll, 0, maxScroll());
	}

	private static double percent(Catalog.Entry entry) {
		try {
			return Double.parseDouble(entry.chance().replaceAll("[^0-9.]", ""));
		} catch (NumberFormatException e) {
			return Double.MAX_VALUE;
		}
	}

	private int maxScroll() {
		int total = lines.stream().mapToInt(Line::height).sum();
		return Math.max(0, total - (listBottom - listTop));
	}

	/** {done, total} of a category or group. */
	private int[] tally(String name, boolean isGroup) {
		int done = 0;
		int total = 0;
		for (Catalog.Entry entry : game.catalog.tracker()) {
			if (name.equals("All") || name.equals(isGroup ? Draw.path(entry) : entry.category())) {
				total++;
				if (game.progress().has(entry.id())) {
					done++;
				}
			}
		}
		return new int[]{done, total};
	}

	private static int categoryColor(String group) {
		if (group.startsWith("Slayers")) {
			return 0xFFFF5555;
		}
		if (group.startsWith("Dungeons")) {
			return 0xFFC77DFF;
		}
		if (group.startsWith("Kuudra")) {
			return 0xFFFF9944;
		}
		if (group.startsWith("Fishing")) {
			return 0xFF4AA8FF;
		}
		return group.startsWith("Mining") ? 0xFF55DDDD : 0xFF66DD66;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		extractTransparentBackground(g);
		g.fill(left, top, left + panelWidth, top + panelHeight, 0xF0141418);
		g.outline(left, top, panelWidth, panelHeight, 0xFF3A3A44);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		drawHeader(g, mouseX, mouseY);
		drawCategories(g, mouseX, mouseY);
		drawButtons(g, mouseX, mouseY);
		Catalog.Entry hovered = drawList(g, mouseX, mouseY);
		String detect = game.settings.inventoryDetection ? "inventory, chat" : "chat";
		String footer = panelWidth < 450 ? "Click to tick • Auto: " + detect + " • /droptracker help"
				: "Left-click a drop to tick/untick • Auto-detect: " + detect + " (new drops only) • /droptracker help";
		g.text(font, Draw.trim(font, footer, panelWidth - 12), left + 6, top + panelHeight - 11, 0xFF7A7A85);
		super.extractRenderState(g, mouseX, mouseY, delta);
		if (hovered != null) {
			g.setComponentTooltipForNextFrame(font, tooltip(hovered), mouseX, mouseY);
		}
	}

	private void drawHeader(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		String title = "§lSKYBLOCK DROP TRACKER";
		g.text(font, title, left + 6, top + 8, 0xFFFFAA00);
		button(g, left + 14 + font.width(title), top + 5, "Move / resize HUD", false, mouseX, mouseY);
		int[] all = tally("All", false);
		String count = all[0] + " / " + all[1] + " dropped";
		g.text(font, count, left + panelWidth - 6 - font.width(count), top + 4, 0xFFE0E0E0);
		String percent = Draw.percent(all[0], all[1]);
		g.text(font, percent, left + panelWidth - 6 - font.width(percent), top + 14, 0xFF55DD55);
		Draw.bar(g, left + 6, top + 23, panelWidth - 12, 2, all[0], all[1], 0xFF55DD55);
	}

	private int categoryStep() {
		return Math.min(26, (listBottom - top - 28) / CATEGORIES.length);
	}

	private void drawCategories(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int step = categoryStep();
		int y = top + 28;
		for (String name : CATEGORIES) {
			boolean selected = name.equals(category);
			if (selected || Draw.inside(mouseX, mouseY, left + 4, y, SIDE - 4, step - 2)) {
				g.fill(left + 4, y, left + SIDE, y + step - 2, selected ? 0xFF2E2E38 : 0xFF222229);
			}
			int[] tally = tally(name, false);
			g.text(font, name, left + 9, y + 3, selected ? 0xFFFFFFFF : 0xFFB0B0BA);
			String count = tally[0] + "/" + tally[1];
			g.text(font, count, left + SIDE - 5 - font.width(count), y + 3, 0xFF8A8A95);
			Draw.bar(g, left + 9, y + step - 7, SIDE - 14, 2, tally[0], tally[1], 0xFF55DD55);
			y += step;
		}
	}

	private void drawButtons(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int x = left + SIDE + 10 + searchWidth();
		for (int i = 0; i < FILTERS.length; i++) {
			x += button(g, x, top + 28, FILTERS[i], filter == i, mouseX, mouseY) + 2;
		}
		x += 4;
		String[] sorts = sorts();
		for (int i = 0; i < sorts.length; i++) {
			x += button(g, x, top + 28, sorts[i], sort == i, mouseX, mouseY) + 2;
		}
	}

	private int button(GuiGraphicsExtractor g, int x, int y, String label, boolean selected, int mouseX, int mouseY) {
		int width = font.width(label) + 8;
		boolean hover = Draw.inside(mouseX, mouseY, x, y, width, 13);
		g.fill(x, y, x + width, y + 13, selected ? 0xFF1F3A24 : hover ? 0xFF2E2E38 : 0xFF222229);
		g.outline(x, y, width, 13, selected ? 0xFF55DD55 : 0xFF3A3A44);
		g.text(font, label, x + 4, y + 3, selected ? 0xFF88FF88 : 0xFFB0B0BA);
		return width;
	}

	private Catalog.Entry drawList(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		Catalog.Entry hovered = null;
		int x = left + SIDE + 6;
		int right = left + panelWidth - 8;
		boolean overList = Draw.inside(mouseX, mouseY, x, listTop, right - x, listBottom - listTop);
		g.enableScissor(x, listTop, right, listBottom);
		int y = listTop - scroll;
		for (Line line : lines) {
			boolean visible = y + line.height() > listTop && y < listBottom;
			boolean hover = overList && mouseY >= y && mouseY < y + line.height();
			if (visible && line.entry() == null) {
				int color = categoryColor(line.group());
				int[] tally = tally(line.group(), true);
				g.fill(x, y + 1, right, y + HEADER - 1, hover ? 0xFF2A2A33 : 0xFF202027);
				g.fill(x, y + 1, x + 2, y + HEADER - 1, color);
				g.text(font, (COLLAPSED.contains(line.group()) ? "▶ " : "▼ ") + line.group(), x + 6, y + 3, color);
				String count = tally[0] + "/" + tally[1];
				g.text(font, count, right - 54 - font.width(count), y + 3, 0xFF9A9AA5);
				Draw.bar(g, right - 48, y + 5, 44, 3, tally[0], tally[1], 0xFF55DD55);
			} else if (visible) {
				Catalog.Entry entry = line.entry();
				boolean has = game.progress().has(entry.id());
				if (hover) {
					g.fill(x, y, right, y + ROW, 0xFF2C2C36);
					hovered = entry;
				}
				g.outline(x + 8, y + 2, 7, 7, has ? 0xFF55DD55 : 0xFF6A6A75);
				if (has) {
					g.fill(x + 10, y + 4, x + 13, y + 7, 0xFF55DD55);
				}
				String chance = entry.chance();
				int nameWidth = right - x - 30 - font.width(chance);
				g.text(font, Draw.trim(font, entry.name(), nameWidth), x + 20, y + 2, has ? 0xFF66DD66 : 0xFFDADAE0);
				g.text(font, chance, right - 4 - font.width(chance), y + 2, Draw.chance(chance));
			}
			y += line.height();
		}
		g.disableScissor();
		if (lines.isEmpty()) {
			g.centeredText(font, "Nothing to show", (x + right) / 2, listTop + 20, 0xFF7A7A85);
		}
		int max = maxScroll();
		if (max > 0) {
			int track = listBottom - listTop;
			int thumb = Math.max(12, track * track / (track + max));
			int at = listTop + (track - thumb) * scroll / max;
			g.fill(right + 2, listTop, right + 4, listBottom, 0xFF222229);
			g.fill(right + 2, at, right + 4, at + thumb, 0xFF6A6A75);
		}
		return hovered;
	}

	private List<Component> tooltip(Catalog.Entry entry) {
		List<Component> text = new ArrayList<>();
		Catalog.Item item = entry.items().isEmpty() ? null : game.catalog.item(entry.items().getFirst());
		text.add(Component.literal("§l" + entry.name()).withColor(item == null ? 0xFFFFFF : Draw.rarity(item.color())));
		text.add(Component.literal("§7" + Draw.path(entry)));
		text.add(Component.literal("§7Drop rate: §f" + entry.chance()));
		if (!entry.note().isEmpty()) {
			text.add(Component.literal("§8" + entry.note()));
		}
		Progress.Tick tick = game.progress().dropped.get(entry.id());
		if (tick == null) {
			text.add(Component.literal("§c✘ Not dropped yet"));
			text.add(Component.literal("§eClick to tick manually"));
		} else {
			text.add(Component.literal("§a✔ " + (tick.manual() ? "Ticked " : "Dropped ")
					+ DATE.format(Instant.ofEpochMilli(tick.time()))));
			text.add(Component.literal("§eClick to untick"));
		}
		return text;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		setFocused(null);
		double mx = event.x();
		double my = event.y();
		if (event.button() != 0) {
			return false;
		}
		int hudX = left + 14 + font.width("§lSKYBLOCK DROP TRACKER");
		if (Draw.inside(mx, my, hudX, top + 5, font.width("Move / resize HUD") + 8, 13)) {
			minecraft.gui.setScreen(new HudEditScreen(game, this));
			return true;
		}
		int step = categoryStep();
		for (int i = 0; i < CATEGORIES.length; i++) {
			if (Draw.inside(mx, my, left + 4, top + 28 + i * step, SIDE - 4, step - 2)) {
				category = CATEGORIES[i];
				scroll = 0;
				rebuild();
				return true;
			}
		}
		int x = left + SIDE + 10 + searchWidth();
		String[] sorts = sorts();
		for (int i = 0; i < FILTERS.length + sorts.length; i++) {
			if (i == FILTERS.length) {
				x += 4;
			}
			String label = i < FILTERS.length ? FILTERS[i] : sorts[i - FILTERS.length];
			int buttonWidth = font.width(label) + 8;
			if (Draw.inside(mx, my, x, top + 28, buttonWidth, 13)) {
				if (i < FILTERS.length) {
					filter = i;
				} else {
					sort = i - FILTERS.length;
				}
				scroll = 0;
				rebuild();
				return true;
			}
			x += buttonWidth + 2;
		}
		if (Draw.inside(mx, my, left + SIDE + 6, listTop, panelWidth - SIDE - 14, listBottom - listTop)) {
			int y = listTop - scroll;
			for (Line line : lines) {
				if (my >= y && my < y + line.height()) {
					click(line);
					return true;
				}
				y += line.height();
			}
		}
		return false;
	}

	private void click(Line line) {
		if (line.entry() == null) {
			if (!COLLAPSED.remove(line.group())) {
				COLLAPSED.add(line.group());
			}
		} else if (game.progress().has(line.entry().id())) {
			game.progress().untick(line.entry().id());
		} else {
			game.progress().tick(line.entry().id(), true);
		}
		game.save();
		rebuild();
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		scroll = Math.clamp(scroll - (int) Math.round(scrollY * ROW * 3), 0, maxScroll());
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
