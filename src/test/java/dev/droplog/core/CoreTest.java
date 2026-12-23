package dev.droplog.core;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreTest {
	private static final Catalog CATALOG = Catalog.loadBundled();

	private ChatParser parser;
	private Engine engine;
	private Progress progress;

	@BeforeEach
	void setUp() {
		parser = new ChatParser(CATALOG);
		engine = new Engine(CATALOG);
		progress = new Progress();
	}

	private ChatParser.Drop onlyDrop(String line) {
		List<ChatParser.Event> events = parser.parse(line, "");
		assertEquals(1, events.size(), line + " -> " + events);
		return (ChatParser.Drop) events.getFirst();
	}

	private Engine.Unlocks apply(ChatParser.Drop drop, long now) {
		return engine.drop(progress, null, drop.name(), drop.rarity(), drop.amount(), drop.origin(), now);
	}

	@Test
	void catalogIsConsistent() {
		assertTrue(CATALOG.tracker().size() > 300);
		assertEquals(CATALOG.tracker().size(), CATALOG.tracker().stream().map(Catalog.Entry::id).distinct().count());
		for (Catalog.Source source : CATALOG.log()) {
			for (String item : source.items()) {
				assertNotNull(CATALOG.item(item), source.key() + " " + item);
			}
		}
		for (Catalog.Entry entry : CATALOG.tracker()) {
			entry.items().forEach(item -> assertNotNull(CATALOG.item(item), entry.name()));
		}
	}

	@Test
	void readsCommonDropLines() {
		assertEquals("Warden Heart", onlyDrop("§d§lCRAZY RARE DROP!  §6Warden Heart §b(+123% ✯ Magic Find)").name());
		assertEquals("Revenant Catalyst", onlyDrop("§9§lVERY RARE DROP!  §7(§f§9Revenant Catalyst§7) §b(+12% Magic Find)").name());
		assertEquals("Smite VI", onlyDrop("§9§lVERY RARE DROP!  §7(§9Enchanted Book (Smite VI)§7)").name());
		assertEquals("SNAKE_RUNE", CATALOG.idForName(onlyDrop("§9§lVERY RARE DROP!  §7(§f§a◆ Snake Rune I§7)").name()));
		assertEquals("Enderman Pet", onlyDrop("§b§lPET DROP! §r§5Enderman §b(+40 ✯ Magic Find)").name());
		assertEquals(3, onlyDrop("§6§lRARE DROP! §9Foul Flesh §8x3").amount());
		assertEquals("Griffin Feather", onlyDrop("§6§lRARE DROP! §eYou dug out a §9Griffin Feather§e!").name());
		assertEquals(5, onlyDrop("§6⛃ §lGOOD CATCH! §bYou caught §aInk Sac x5§b!").amount());
	}

	@Test
	void playersCannotFakeDrops() {
		assertTrue(parser.parse("§b[MVP+] Someone§f: RARE DROP! (Warden Heart)", "").isEmpty());
		assertTrue(parser.parse("§9Party §8> §aFriend§f: PET DROP! Enderman", "").isEmpty());
		assertTrue(parser.parse("Guild > Friend: VERY RARE DROP! (Warden Heart)", "").isEmpty());
	}

	@Test
	void readsSackSummaryAndRewardChests() {
		List<ChatParser.Event> sack = parser.parse("§6[Sacks] §a+3§e items. (Last 30s.)",
				"Added items:\n  +3 Revenant Flesh (Combat Sack)\n  +1 Nothing Real (Combat Sack)");
		assertEquals(1, sack.size());
		assertEquals(3, ((ChatParser.Drop) sack.getFirst()).amount());

		assertTrue(parser.parse("§r  §r§8§lOBSIDIAN CHEST REWARDS", "").isEmpty());
		assertEquals("Necron's Handle", onlyDrop("    §r§6Necron's Handle").name());
		assertTrue(parser.parse("§a§l▬▬▬▬▬▬▬▬", "").isEmpty());
		assertTrue(parser.parse("    §r§6Necron's Handle", "").isEmpty(), "the block has ended");
	}

	@Test
	void countsBossesAndPurchases() {
		assertEquals(List.of(new ChatParser.Kill("Dungeons/Floor 7")),
				parser.parse("                  §r§c☠ §r§eDefeated §r§cNecron §r§ein §r§a05m 12s", ""));
		assertEquals(List.of(new ChatParser.SlayerDone()), parser.parse("  §r§a§lSLAYER QUEST COMPLETE!", ""));
		assertEquals(List.of(new ChatParser.NotADrop("Enchanted Diamond")),
				parser.parse("§6[Bazaar] §7Bought §a5§7x §aEnchanted Diamond §7for §6100 coins§7!", ""));
		assertEquals(List.of(new ChatParser.Profile("Raspberry")),
				parser.parse("§aYou are playing on profile: §eRaspberry", ""));
	}

	@Test
	void oneDropTicksBothListsOnce() {
		Engine.Unlocks first = apply(onlyDrop("§6§lRARE DROP! §6Warden Heart"), 1_000);
		assertEquals(List.of("WARDEN_HEART"), first.logItems());
		assertEquals(1, first.entries().size());
		// the same heart then shows up in the inventory
		engine.drop(progress, "WARDEN_HEART", "Warden Heart", "", 1, Ledger.Origin.INVENTORY, 3_000);
		assertEquals(1, progress.count("WARDEN_HEART"));
		// a second one, much later, counts but unlocks nothing
		Engine.Unlocks again = apply(onlyDrop("§6§lRARE DROP! §6Warden Heart"), 100_000);
		assertTrue(again.isEmpty());
		assertEquals(2, progress.count("WARDEN_HEART"));
	}

	@Test
	void aLaterDropIsNotMistakenForADuplicate() {
		// picked up without any message, then a second one is announced ten seconds later
		engine.drop(progress, "SCYTHE_BLADE", "Scythe Blade", "", 1, Ledger.Origin.INVENTORY, 1_000);
		apply(onlyDrop("RARE DROP! Scythe Blade"), 11_000);
		assertEquals(2, progress.count("SCYTHE_BLADE"));
		// its pickup and sack summary are the same item
		engine.drop(progress, "SCYTHE_BLADE", "Scythe Blade", "", 1, Ledger.Origin.SACK, 35_000);
		assertEquals(2, progress.count("SCYTHE_BLADE"));
	}

	@Test
	void rarityListedPetsNeedTheRightRarity() {
		Engine.Unlocks unknown = engine.drop(progress, "PET_ENDERMAN", "Enderman", "", 1, Ledger.Origin.INVENTORY, 0);
		assertTrue(unknown.entries().stream().noneMatch(e -> !e.rarity().isEmpty()));
		Engine.Unlocks epic = engine.drop(progress, "PET_ENDERMAN", "Enderman", "5", 1, Ledger.Origin.INVENTORY, 90_000);
		assertTrue(epic.entries().stream().anyMatch(e -> e.name().equals("Epic Enderman")));
		assertTrue(epic.entries().stream().noneMatch(e -> e.name().equals("Legendary Enderman")));
	}

	@Test
	void savesBacksUpAndSurvivesDamage(@TempDir Path directory) throws IOException {
		Path file = directory.resolve("profiles/apple.json");
		progress.add("WARDEN_HEART", 2);
		progress.tick("x", true);
		progress.kill("Slayers/Revenant Horror");
		progress.save(file);
		assertFalse(progress.dirty());

		Progress loaded = Progress.load(file);
		assertEquals(2, loaded.count("WARDEN_HEART"));
		assertTrue(loaded.has("x"));
		assertEquals(1, loaded.killCount("Slayers/Revenant Horror"));
		assertEquals(1, Files.list(file.getParent().resolve("backups")).count());

		Files.writeString(file, "{ broken");
		assertEquals(0, Progress.load(file).count("WARDEN_HEART"));
		assertTrue(Files.list(file.getParent()).anyMatch(p -> p.getFileName().toString().contains("damaged")));
	}
}
