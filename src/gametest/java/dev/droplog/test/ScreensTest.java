package dev.droplog.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.droplog.DropLogMod;
import dev.droplog.Game;
import dev.droplog.ui.HudEditScreen;
import dev.droplog.ui.LogScreen;
import dev.droplog.ui.TrackerScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

/** Drives the real client: drops arrive as server messages and items, then every screen is captured. */
public class ScreensTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(100);
			context.runOnClient(client -> DropLogMod.game().settings.everywhere = true);
			context.waitTicks(100);

			// a slayer drop through the real chat path, with its colours
			world.getServer().runCommand("tellraw @a [{\"text\":\"RARE DROP! \",\"color\":\"gold\",\"bold\":true},"
					+ "{\"text\":\"(\",\"color\":\"gray\"},{\"text\":\"Warden Heart\",\"color\":\"gold\"},"
					+ "{\"text\":\")\",\"color\":\"gray\"}]");
			context.waitTicks(20);
			expect(context, "WARDEN_HEART", 1);

			// an item that simply appears in the inventory
			world.getServer().runCommand("give @a minecraft:player_head[minecraft:custom_data={id:\"BEHEADED_HORROR\"}]");
			context.waitTicks(30);
			expect(context, "BEHEADED_HORROR", 1);
			context.takeScreenshot(TestScreenshotOptions.of("1-hud-and-popups").withSize(1280, 720));

			// the same drop reported twice counts once
			world.getServer().runCommand("tellraw @a \"RARE DROP! Scythe Blade\"");
			context.waitTicks(5);
			world.getServer().runCommand("give @a minecraft:diamond[minecraft:custom_data={id:\"SCYTHE_BLADE\"}]");
			context.waitTicks(30);
			expect(context, "SCYTHE_BLADE", 1);

			context.runOnClient(client -> {
				Game game = DropLogMod.game();
				for (String line : new String[]{
						"VERY RARE DROP! (Snake Rune I)", "PET DROP! Baby Yeti", "RARE DROP! Foul Flesh x27",
						"RARE DROP! Revenant Catalyst x3", "CRAZY RARE DROP! (Summoning Eye)",
						"TROPHY FISH! You caught a Sulphur Skitter BRONZE."}) {
					game.read(line, "");
				}
				game.progress().kill("Slayers/Revenant Horror");
			});
			context.waitTicks(10);
			context.takeScreenshot(TestScreenshotOptions.of("2-hud-later").withSize(1280, 720));

			// hide the vanilla toasts of the test world
			context.runOnClient(client -> client.gui.toastManager().clear());
			context.setScreen(() -> new TrackerScreen(DropLogMod.game()));
			context.waitTicks(10);
			context.takeScreenshot("3-tracker");

			// click the first drop (Smite 6): below the first group header
			int[] size = size(context);
			int panelWidth = Math.min(460, size[0] - 8);
			int panelHeight = Math.min(300, size[1] - 8);
			int left = (size[0] - panelWidth) / 2;
			int top = (size[1] - panelHeight) / 2;
			int before = ticked(context);
			click(context, left + 150, top + 44 + 13 + 5, 0);
			if (ticked(context) != before + 1) {
				throw new AssertionError("clicking a drop did not tick it");
			}
			// the Dungeons category button, third in the left column
			click(context, left + 40, top + 28 + 2 * 26 + 8, 0);
			context.takeScreenshot("4-tracker-dungeons");

			context.setScreen(() -> new LogScreen(DropLogMod.game()));
			context.waitTicks(10);
			context.takeScreenshot("5-log-slayers");

			// Fishing tab, then add and remove on the first item of its first page
			int logWidth = Math.min(420, size[0] - 8);
			int logHeight = Math.min(260, size[1] - 8);
			int logLeft = (size[0] - logWidth) / 2;
			int logTop = (size[1] - logHeight) / 2;
			click(context, logLeft + 3 + (logWidth - 6) * 7 / 14, logTop + 26, 0);
			String first = DropLogMod.game().catalog.log().stream()
					.filter(source -> source.tab().equals("Fishing")).findFirst().orElseThrow().items().getFirst();
			int cellX = logLeft + Math.min(136, logWidth / 3) + 19;
			int cellY = logTop + 18 + 17 + 2 + 40 + 9;
			click(context, cellX, cellY, 0);
			click(context, cellX, cellY, 0);
			click(context, cellX, cellY, 1);
			expect(context, first, 1);
			context.takeScreenshot("6-log-fishing");

			context.setScreen(() -> new HudEditScreen(DropLogMod.game(), null));
			context.waitTicks(10);
			context.takeScreenshot("7-hud-edit");
			context.setScreen(() -> null);
			context.waitTicks(10);

			// items that arrive while a menu is open (storage, bazaar) are not drops
			context.runOnClient(client -> client.gui.setScreen(new InventoryScreen(client.player)));
			context.waitTicks(10);
			world.getServer().runCommand("give @a minecraft:stick[minecraft:custom_data={id:\"REVENANT_VISCERA\"}]");
			context.waitTicks(30);
			context.setScreen(() -> null);
			context.waitTicks(30);
			expect(context, "REVENANT_VISCERA", 0);

			// keys and commands
			context.getInput().pressKey(InputConstants.KEY_J);
			context.waitForScreen(TrackerScreen.class);
			context.setScreen(() -> null);
			context.getInput().pressKey(InputConstants.KEY_K);
			context.waitForScreen(LogScreen.class);
			context.setScreen(() -> null);
			command(context, "droptracker");
			context.waitForScreen(TrackerScreen.class);
			context.setScreen(() -> null);
			command(context, "clog");
			context.waitForScreen(LogScreen.class);
			context.setScreen(() -> null);
			command(context, "collectionlog");
			context.waitForScreen(LogScreen.class);
			context.setScreen(() -> null);
			command(context, "droptracker hud");
			context.waitForScreen(HudEditScreen.class);
			context.setScreen(() -> null);
			command(context, "droplog test &6&lRARE DROP! &9Foul Flesh");
			context.waitTicks(5);
			command(context, "droptracker reset");
			context.waitTicks(5);
			if (ticked(context) == 0) {
				throw new AssertionError("reset must ask to be confirmed first");
			}
			command(context, "droptracker reset confirm");
			context.waitTicks(5);
			if (ticked(context) != 0) {
				throw new AssertionError("reset did not clear the ticks");
			}
		}
	}

	private static void command(ClientGameTestContext context, String command) {
		context.runOnClient(client -> client.getConnection().sendCommand(command));
	}

	private static int[] size(ClientGameTestContext context) {
		return context.computeOnClient(client -> new int[]{
				client.getWindow().getGuiScaledWidth(), client.getWindow().getGuiScaledHeight()});
	}

	private static int ticked(ClientGameTestContext context) {
		return context.computeOnClient(client -> DropLogMod.game().progress().dropped.size());
	}

	/** Clicks a point given in GUI coordinates. */
	private static void click(ClientGameTestContext context, int x, int y, int button) {
		int scale = context.computeOnClient(client -> (int) client.getWindow().getGuiScale());
		context.getInput().setCursorPos(x * scale, y * scale);
		context.waitTicks(2);
		context.getInput().pressMouse(button);
		context.waitTicks(5);
	}

	private static void expect(ClientGameTestContext context, String item, int count) {
		int actual = context.computeOnClient(client -> DropLogMod.game().progress().count(item));
		if (actual != count) {
			throw new AssertionError(item + ": expected " + count + " but the log has " + actual);
		}
	}
}
