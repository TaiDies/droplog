package dev.droplog.core;

import java.util.Locale;
import java.util.regex.Pattern;

/** String helpers shared by the catalog and the chat parser. */
public final class Text {
	/** Colour codes and the private-use glyphs of Hypixel's resource pack. */
	private static final Pattern CODES = Pattern.compile("§.|[\\uE000-\\uF8FF]");
	private static final Pattern SYMBOLS = Pattern.compile("[◆✿⚚✦➊]");
	private static final Pattern SPACES = Pattern.compile("\\s+");

	private Text() {
	}

	public static String strip(String text) {
		return CODES.matcher(text).replaceAll("");
	}

	/** The form names are compared in. */
	public static String norm(String text) {
		String plain = SYMBOLS.matcher(strip(text).toLowerCase(Locale.ROOT).replace('’', '\'')).replaceAll("");
		return SPACES.matcher(plain).replaceAll(" ").trim();
	}
}
