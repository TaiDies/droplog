package dev.droplog.ui;

import dev.droplog.core.Catalog;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Locale;

/** Small drawing helpers and the rarity colours. */
final class Draw {
	private Draw() {
	}

	static int rarity(String code) {
		return 0xFF000000 | switch (code) {
			case "a" -> 0x55FF55;
			case "9" -> 0x5555FF;
			case "5" -> 0xAA00AA;
			case "6" -> 0xFFAA00;
			case "d" -> 0xFF55FF;
			case "b" -> 0x55FFFF;
			case "c" -> 0xFF5555;
			default -> 0xFFFFFF;
		};
	}

	/** Colour of a drop chance such as "0.4%": the rarer, the warmer. */
	static int chance(String chance) {
		double percent;
		try {
			percent = Double.parseDouble(chance.replaceAll("[^0-9.]", ""));
		} catch (NumberFormatException e) {
			return 0xFF9A9AA5;
		}
		if (percent <= 0.01) {
			return 0xFFFF5555;
		}
		if (percent < 1) {
			return 0xFFFFAA00;
		}
		if (percent < 2.5) {
			return 0xFFD65CD6;
		}
		return percent <= 10 ? 0xFF4AA8FF : 0xFFE0E0E0;
	}

	static void bar(GuiGraphicsExtractor g, int x, int y, int width, int height, int done, int total, int color) {
		g.fill(x, y, x + width, y + height, 0xFF2A2A30);
		if (done > 0 && total > 0) {
			g.fill(x, y, x + Math.max(1, (int) ((long) width * done / total)), y + height, color);
		}
	}

	static String percent(int done, int total) {
		return String.format(Locale.ROOT, "%.1f%%", total == 0 ? 0 : done * 100.0 / total);
	}

	static String trim(Font font, String text, int width) {
		if (font.width(text) <= width) {
			return text;
		}
		return font.plainSubstrByWidth(text, width - font.width("...")) + "...";
	}

	static String path(Catalog.Entry entry) {
		return entry.category() + " > " + entry.source();
	}

	static boolean inside(double mx, double my, int x, int y, int width, int height) {
		return mx >= x && mx < x + width && my >= y && my < y + height;
	}
}
