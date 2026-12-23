package dev.droplog;

import dev.droplog.core.Catalog;
import dev.droplog.core.ChatParser;
import dev.droplog.core.Engine;
import dev.droplog.core.Ledger;
import dev.droplog.core.Progress;
import dev.droplog.core.Text;
import dev.droplog.ui.Popups;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The running mod: the current profile's progress and everything that feeds it. */
public final class Game {
	private static final Pattern TAB_PROFILE = Pattern.compile("^\\s*Profile: (\\w+)");
	private static final Pattern PLAYER_CHAT = Pattern.compile(
			"^(?:(?:Party|Guild|Officer|Co-op|From|To)\\b|(?:\\[[^\\]]*] )*(?:\\S )?\\w{2,16}(?: \\S+)?: ).*");

	public final Catalog catalog = Catalog.loadBundled();
	public final Path directory;
	public final Settings settings;

	private final Engine engine = new Engine(catalog);
	private final ChatParser parser = new ChatParser(catalog);
	private final InventoryWatcher inventory = new InventoryWatcher();

	private Progress progress;
	private boolean onSkyBlock;
	private String slayer;
	private String area = "";
	private int ticks;

	Game(Path directory) {
		this.directory = directory;
		settings = Settings.load(directory.resolve("settings.json"));
		progress = Progress.load(profileFile(settings.profile));
	}

	public Progress progress() {
		return progress;
	}

	/** Whether drops are being detected right now. */
	public boolean active() {
		return onSkyBlock || settings.everywhere;
	}

	private Path profileFile(String profile) {
		return directory.resolve("profiles").resolve(profile + ".json");
	}

	public void useProfile(String name) {
		String profile = name.toLowerCase(Locale.ROOT);
		if (!profile.equals(settings.profile)) {
			save();
			settings.profile = profile;
			saveSettings();
			progress = Progress.load(profileFile(profile));
			engine.reset();
			inventory.reset(System.currentTimeMillis(), 4_000);
		}
	}

	public void save() {
		if (progress.dirty()) {
			progress.save(profileFile(settings.profile));
		}
	}

	public void saveSettings() {
		settings.save(directory.resolve("settings.json"));
	}

	/** Unticks everything on this profile, after saving a backup. */
	public void reset() {
		save();
		Progress.backup(profileFile(settings.profile), "before-reset-" + System.currentTimeMillis());
		progress.clear();
		save();
	}

	void tick(Minecraft client) {
		ticks++;
		if (ticks % 20 == 0) {
			readScoreboard(client);
			readTabList(client);
			save();
		}
		if (ticks % 4 == 0) {
			long now = System.currentTimeMillis();
			if (!active() || !settings.inventoryDetection) {
				inventory.reset(now, 2_000);
				return;
			}
			for (InventoryWatcher.Gain gain : inventory.poll(client, catalog, now)) {
				Items.Found item = gain.item();
				apply(item.id(), item.name(), item.rarity(), gain.amount(), Ledger.Origin.INVENTORY);
			}
		}
	}

	void message(Component message) {
		String legacy = legacy(message);
		if (settings.debug && onSkyBlock) {
			debug(legacy);
		}
		if (active()) {
			read(legacy, hover(message));
		}
	}

	/** Handles one system message; also used by /droplog test. */
	public void read(String legacy, String hover) {
		long now = System.currentTimeMillis();
		for (ChatParser.Event event : parser.parse(legacy, hover)) {
			switch (event) {
				case ChatParser.Drop drop -> apply(null, drop.name(), drop.rarity(), drop.amount(), drop.origin());
				case ChatParser.Kill kill -> progress.kill(kill.source() != null ? kill.source() : fishingPage());
				case ChatParser.SlayerDone done -> {
					if (slayer != null) {
						progress.kill("Slayers/" + slayer);
					}
				}
				case ChatParser.NotADrop not -> inventory.ignore(not.name(), now);
				case ChatParser.Profile profile -> useProfile(profile.name());
			}
		}
	}

	private void apply(String item, String name, String rarity, int amount, Ledger.Origin origin) {
		Engine.Unlocks unlocks = engine.drop(progress, item, name, rarity, amount, origin, System.currentTimeMillis());
		if (!unlocks.isEmpty()) {
			Popups.show(this, unlocks);
			save();
		}
	}

	private void readScoreboard(Minecraft client) {
		boolean skyBlock = false;
		if (client.level != null) {
			Scoreboard scoreboard = client.level.getScoreboard();
			Objective sidebar = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
			if (sidebar != null) {
				skyBlock = Text.strip(sidebar.getDisplayName().getString()).contains("SKYBLOCK");
				for (PlayerScoreEntry entry : scoreboard.listPlayerScores(sidebar)) {
					PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
					String line = Text.strip(PlayerTeam.formatNameForTeam(team, entry.ownerName()).getString());
					for (var source : catalog.log()) {
						// "Revenant Horror IV" under "Slayer Quest"
						if (source.tab().equals("Slayers") && line.contains(source.source())) {
							slayer = source.source();
						}
					}
					if (line.contains("⏣") || line.contains("ф")) {
						area = line;
					}
				}
			}
		}
		onSkyBlock = skyBlock;
	}

	private void readTabList(Minecraft client) {
		if (!onSkyBlock || client.getConnection() == null) {
			return;
		}
		for (PlayerInfo player : client.getConnection().getListedOnlinePlayers()) {
			Component name = player.getTabListDisplayName();
			if (name == null) {
				continue;
			}
			String line = Text.strip(name.getString());
			Matcher m = TAB_PROFILE.matcher(line);
			if (m.find()) {
				useProfile(m.group(1));
			} else if (line.trim().startsWith("Area: ") || line.trim().startsWith("Dungeon: ")) {
				area = line.trim();
			}
		}
	}

	/** The fishing page a sea creature kill belongs to, going by where the player is. */
	private String fishingPage() {
		String[][] places = {
				{"Crimson", "Crimson Isle"}, {"Crystal", "Crystal Hollows & Mines"},
				{"Dwarven", "Crystal Hollows & Mines"}, {"Jerry", "Jerry's Workshop"},
				{"Bayou", "Backwater Bayou"}, {"Moonglade", "Moonglade Marsh"}, {"Galatea", "Moonglade Marsh"},
				{"Lotus", "Lotus Atoll"}, {"Torrhus", "Torrhus Canyon"}};
		for (String[] place : places) {
			if (area.contains(place[0])) {
				return "Fishing/" + place[1];
			}
		}
		return "Fishing/Water";
	}

	private void debug(String legacy) {
		String plain = Text.strip(legacy);
		if (PLAYER_CHAT.matcher(plain).matches()) {
			return;
		}
		try {
			Files.createDirectories(directory);
			Files.writeString(directory.resolve("chat-debug.log"),
					LocalTime.now().withNano(0) + " " + legacy.replace("\n", "\\n") + "\n", StandardCharsets.UTF_8,
					StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (IOException e) {
			System.err.println("[DropLog] debug log failed: " + e);
		}
	}

	/** The message with its colours written back as § codes. */
	private static String legacy(Component message) {
		StringBuilder text = new StringBuilder();
		message.visit((style, part) -> {
			TextColor color = style.getColor();
			if (color != null) {
				for (ChatFormatting format : ChatFormatting.values()) {
					TextColor other = TextColor.fromLegacyFormat(format);
					if (other != null && other.getValue() == color.getValue()) {
						text.append(format.toString());
						break;
					}
				}
			}
			text.append(part);
			return Optional.empty();
		}, Style.EMPTY);
		return text.toString();
	}

	private static String hover(Component message) {
		List<String> texts = new ArrayList<>();
		for (Component part : message.toFlatList()) {
			if (part.getStyle().getHoverEvent() instanceof HoverEvent.ShowText shown) {
				String text = shown.value().getString();
				if (!texts.contains(text)) {
					texts.add(text);
				}
			}
		}
		return String.join("\n", texts);
	}
}
