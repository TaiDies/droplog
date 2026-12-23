package dev.droplog;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.droplog.ui.Hud;
import dev.droplog.ui.HudEditScreen;
import dev.droplog.ui.LogScreen;
import dev.droplog.ui.Popups;
import dev.droplog.ui.TrackerScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;
import java.util.function.Predicate;

public final class DropLogMod implements ClientModInitializer {
	private static Game game;

	/** A screen asked for by a command, opened once the chat box has closed. */
	private Screen pending;

	/** The running mod, for tests. */
	public static Game game() {
		return game;
	}

	@Override
	public void onInitializeClient() {
		game = new Game(FabricLoader.getInstance().getConfigDir().resolve("droplog"));

		KeyMapping.Category keys = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("droplog", "keys"));
		KeyMapping trackerKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.droplog.tracker", InputConstants.KEY_J, keys));
		KeyMapping logKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.droplog.log", InputConstants.KEY_K, keys));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			game.tick(client);
			while (trackerKey.consumeClick()) {
				pending = new TrackerScreen(game);
			}
			while (logKey.consumeClick()) {
				pending = new LogScreen(game);
			}
			if (pending != null) {
				client.gui.setScreen(pending);
				pending = null;
			}
		});

		// read before other mods get a chance to hide a message
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
			if (!overlay) {
				game.message(message);
			}
			return true;
		});

		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("droplog", "hud"), (graphics, delta) -> {
			Hud.render(game, graphics);
			Popups.render(graphics);
		});

		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> game.save());

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> {
			dispatcher.register(ClientCommands.literal("droptracker")
					.executes(context -> open(new TrackerScreen(game)))
					.then(ClientCommands.literal("help").executes(context -> help(context.getSource())))
					.then(ClientCommands.literal("hud").executes(context -> open(new HudEditScreen(game, null))))
					.then(ClientCommands.literal("reset")
							.executes(context -> say(context.getSource(),
									"This unticks everything on this profile. Run /droptracker reset confirm"))
							.then(ClientCommands.literal("confirm").executes(context -> {
								game.reset();
								return say(context.getSource(), "Progress reset. A backup is in config/droplog/profiles/backups");
							}))));
			dispatcher.register(ClientCommands.literal("collectionlog").executes(context -> open(new LogScreen(game))));
			dispatcher.register(ClientCommands.literal("clog").executes(context -> open(new LogScreen(game))));
			dispatcher.register(settingsCommand());
		});
	}

	private int open(Screen screen) {
		pending = screen;
		return 1;
	}

	private LiteralArgumentBuilder<FabricClientCommandSource> settingsCommand() {
		return ClientCommands.literal("droplog")
				.executes(context -> help(context.getSource()))
				.then(toggle("hud", s -> s.hud = !s.hud, s -> s.hud))
				.then(toggle("toasts", s -> s.toasts = !s.toasts, s -> s.toasts))
				.then(toggle("banner", s -> s.banner = !s.banner, s -> s.banner))
				.then(toggle("sound", s -> s.sound = !s.sound, s -> s.sound))
				.then(toggle("inventory", s -> s.inventoryDetection = !s.inventoryDetection, s -> s.inventoryDetection))
				.then(toggle("everywhere", s -> s.everywhere = !s.everywhere, s -> s.everywhere))
				.then(toggle("debug", s -> s.debug = !s.debug, s -> s.debug))
				.then(ClientCommands.literal("test")
						.then(ClientCommands.argument("message", StringArgumentType.greedyString()).executes(context -> {
							// lets "&6" stand for a colour code, which the chat box cannot type
							game.read(StringArgumentType.getString(context, "message").replace('&', '§'), "");
							return 1;
						})));
	}

	private LiteralArgumentBuilder<FabricClientCommandSource> toggle(String name, Consumer<Settings> flip,
			Predicate<Settings> value) {
		return ClientCommands.literal(name).executes(context -> {
			flip.accept(game.settings);
			game.saveSettings();
			return say(context.getSource(), name + " is now " + (value.test(game.settings) ? "on" : "off"));
		});
	}

	private static int help(FabricClientCommandSource source) {
		String[] lines = {
				"§6DropLog",
				"§e/droptracker §7(J) drop tracker  §e/clog §7(K) collection log",
				"§e/droptracker hud §7move the box  §e/droptracker reset §7start over",
				"§e/droplog hud|toasts|banner|sound|inventory §7turn things on or off",
				"§e/droplog test <chat line> §7try a drop message, e.g. RARE DROP! (Warden Heart)",
				"§e/droplog debug §7save drop messages to a file for fixing detection",
		};
		for (String line : lines) {
			source.sendFeedback(Component.literal(line));
		}
		return 1;
	}

	private static int say(FabricClientCommandSource source, String text) {
		source.sendFeedback(Component.literal("§6[DropLog] §f" + text));
		return 1;
	}
}
