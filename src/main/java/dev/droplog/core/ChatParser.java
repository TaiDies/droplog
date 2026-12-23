package dev.droplog.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads Hypixel system messages. Every pattern is anchored to the start of the line,
 * so a player typing "RARE DROP!" in chat cannot tick anything.
 */
public final class ChatParser {
	public sealed interface Event {
	}

	/** An item was dropped. {@code rarity} is the colour code in front of its name, or empty. */
	public record Drop(String name, int amount, String rarity, Ledger.Origin origin) implements Event {
	}

	/** A boss or sea creature was beaten. {@code source} is a collection log page key, null for a sea creature. */
	public record Kill(String source) implements Event {
	}

	/** A slayer quest ended; which boss it was comes from the scoreboard. */
	public record SlayerDone() implements Event {
	}

	/**
	 * Items are about to arrive that are not drops (bought, or taken out of storage).
	 * A null name means anything arriving just now.
	 */
	public record NotADrop(String name) implements Event {
	}

	public record Profile(String name) implements Event {
	}

	private static final Pattern DROP = Pattern.compile(
			"^\\s*(?:[^\\w\\s]+\\s*)?(?:PRAY RNGESUS|RNGESUS INCARNATE|CRAZY RARE|VERY RARE|INSANE|UNCOMMON|RARE|PET)"
					+ " (?:DROP|REWARD|CROP)! *(.+)$");
	private static final Pattern CATCH = Pattern.compile(
			"^\\s*(?:[^\\w\\s]+\\s*)?(?:GOOD|GREAT|OUTSTANDING) CATCH! You (?:caught|found) (.+)$");
	private static final Pattern TROPHY = Pattern.compile(
			"^\\s*(?:[^\\w\\s]+\\s*)?TROPHY (?:FISH|FROG)! You caught an? (.+?) (BRONZE|SILVER|GOLD|DIAMOND)\\W*$");
	private static final Pattern DUG = Pattern.compile("^Wow! You dug out (.+?)!.*$");
	private static final Pattern GIFT = Pattern.compile("^[A-Z ]+! (.+?) gift with .+!$");
	private static final Pattern LOOT_HEADER = Pattern.compile(
			"^\\s*(?:(?:WOOD|GOLD|DIAMOND|EMERALD|OBSIDIAN|BEDROCK|PAID|FREE) CHEST REWARDS"
					+ "|CRYSTAL NUCLEUS LOOT BUNDLE|(?:LAPIS|UMBER|TUNGSTEN|VANGUARD|FROZEN) CORPSE LOOT!)\\s*$");
	private static final Pattern DUNGEON = Pattern.compile("^\\s*☠ Defeated (.+?) in [\\dhms ]+.*$");
	private static final Pattern SACK = Pattern.compile("^\\s*\\+([\\d,]+) (.+?)(?: \\(.+Sacks?\\))?\\s*$");
	private static final Pattern MOVED = Pattern.compile(
			"^Moved [\\d,]+ (.+) from your Sacks to your inventory\\.$");
	private static final Pattern BOUGHT = Pattern.compile(
			"^(?:\\[Bazaar\\] (?:Bought|Claimed) [\\d,]+x (.+?) (?:for|worth) .+|You (?:purchased|claimed) (.+?) (?:for|from) .+)$");
	private static final Pattern RETURNED = Pattern.compile(
			"^\\s*(?:You picked up .+ from your (?:item|material) stash!|From stash: .+|Trade completed with .+)$");
	private static final Pattern PROFILE = Pattern.compile("^You are playing on profile: (\\w+).*$");
	private static final Pattern EXTRA = Pattern.compile(
			"\\s*\\((?:\\+[^)]*|[^)]*Magic Find[^)]*|Armor Set Bonus|[\\d,.]+x?)\\)");
	private static final Pattern PREFIX_AMOUNT = Pattern.compile("^([\\d,]+)x (.+)$");
	private static final Pattern SUFFIX_AMOUNT = Pattern.compile("^(.+?) x([\\d,]+)$");

	private final Catalog catalog;
	/** Inside a reward block, until the first line that is not an indented item. */
	private boolean inLoot;

	public ChatParser(Catalog catalog) {
		this.catalog = catalog;
	}

	/**
	 * @param legacy the message with § colour codes
	 * @param hover  hover text of the message, used by the sack summary; may be empty
	 */
	public List<Event> parse(String legacy, String hover) {
		List<Event> events = new ArrayList<>();
		for (String line : legacy.split("\n")) {
			parseLine(line, events);
		}
		if (Text.strip(legacy).startsWith("[Sacks]")) {
			for (String line : Text.strip(hover).split("\n")) {
				Matcher m = SACK.matcher(line);
				if (m.matches() && catalog.knows(m.group(2))) {
					events.add(new Drop(m.group(2), number(m.group(1)), "", Ledger.Origin.SACK));
				}
			}
		}
		return events;
	}

	private void parseLine(String legacy, List<Event> events) {
		String line = Text.strip(legacy);
		Matcher m;
		if (inLoot) {
			if (line.startsWith("  ") && !line.isBlank()) {
				drop(legacy, line.trim(), events);
				return;
			}
			inLoot = false;
		}
		if (LOOT_HEADER.matcher(line).matches()) {
			inLoot = true;
			if (line.contains("CRYSTAL NUCLEUS")) {
				events.add(new Kill("Mining/Crystal Hollows"));
			} else if (line.contains("CORPSE")) {
				events.add(new Kill("Mining/Glacite Mineshafts"));
			}
		} else if ((m = TROPHY.matcher(line)).matches()) {
			events.add(new Drop(m.group(1) + " " + m.group(2), 1, "", Ledger.Origin.CHAT));
		} else if ((m = DROP.matcher(line)).matches() || (m = CATCH.matcher(line)).matches()
				|| (m = DUG.matcher(line)).matches() || (m = GIFT.matcher(line)).matches()) {
			drop(legacy, m.group(1), events);
		} else if (line.trim().equals("SLAYER QUEST COMPLETE!")) {
			events.add(new SlayerDone());
		} else if (line.trim().equals("KUUDRA DOWN!")) {
			events.add(new Kill("Kuudra/Kuudra"));
		} else if ((m = DUNGEON.matcher(line)).matches()) {
			String floor = floorOf(m.group(1));
			if (floor != null) {
				events.add(new Kill("Dungeons/" + floor));
			}
		} else if ((m = MOVED.matcher(line)).matches()) {
			events.add(new NotADrop(m.group(1)));
		} else if (RETURNED.matcher(line).matches()) {
			events.add(new NotADrop(null));
		} else if ((m = BOUGHT.matcher(line)).matches()) {
			events.add(new NotADrop(m.group(1) != null ? m.group(1) : m.group(2)));
		} else if ((m = PROFILE.matcher(line)).matches()) {
			events.add(new Profile(m.group(1)));
		} else if (catalog.creature(line.trim()) != null) {
			events.add(new Kill(null));
		}
	}

	/** Turns the text after the "RARE DROP!" style label into an item, if it names one we know. */
	private void drop(String legacy, String rest, List<Event> events) {
		String name = EXTRA.matcher(rest).replaceAll("").trim().replaceAll("[!.]+$", "");
		name = name.replaceFirst("^You (?:dug out|caught|found) ", "").replaceFirst("^(?:an?|the) ", "");
		if (name.startsWith("(") && name.endsWith(")")) {
			name = name.substring(1, name.length() - 1).trim();
		}
		int amount = 1;
		Matcher m;
		if ((m = PREFIX_AMOUNT.matcher(name)).matches()) {
			amount = number(m.group(1));
			name = m.group(2);
		} else if ((m = SUFFIX_AMOUNT.matcher(name)).matches()) {
			amount = number(m.group(2));
			name = m.group(1);
		}
		String found = resolve(name);
		if (found != null) {
			events.add(new Drop(found, amount, rarityBefore(legacy, name), Ledger.Origin.CHAT));
		}
	}

	private String resolve(String name) {
		List<String> tries = new ArrayList<>();
		tries.add(name);
		// "Enchanted Book (Smite VI)" names the book inside the brackets
		int open = name.indexOf('(');
		if (open >= 0 && name.endsWith(")")) {
			tries.add(name.substring(open + 1, name.length() - 1));
			tries.add(name.substring(0, open).trim());
		}
		String bare = name.replaceFirst("^\\[Lvl \\d+] ", "");
		tries.add(bare);
		tries.add(bare.replaceFirst(" (?:I|II|III)$", ""));
		tries.add(bare + " Pet");
		for (String candidate : tries) {
			if (catalog.knows(candidate)) {
				return candidate;
			}
		}
		return null;
	}

	private static String rarityBefore(String legacy, String name) {
		int at = legacy.indexOf(name);
		for (int i = at - 2; i >= 0; i--) {
			if (legacy.charAt(i) == '§' && "0123456789abcdef".indexOf(legacy.charAt(i + 1)) >= 0) {
				return String.valueOf(legacy.charAt(i + 1));
			}
		}
		return "";
	}

	private static String floorOf(String boss) {
		return switch (boss) {
			case "Bonzo" -> "Floor 1";
			case "Scarf" -> "Floor 2";
			case "The Professor" -> "Floor 3";
			case "Thorn" -> "Floor 4";
			case "Livid" -> "Floor 5";
			case "Sadan" -> "Floor 6";
			case "Necron", "Maxor, Storm, Goldor, and Necron" -> "Floor 7";
			default -> null;
		};
	}

	private static int number(String digits) {
		try {
			return Integer.parseInt(digits.replace(",", ""));
		} catch (NumberFormatException e) {
			return 1;
		}
	}
}
