package dev.droplog.ui;

import dev.droplog.Game;
import dev.droplog.Settings;
import dev.droplog.core.Catalog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** The small "Drop Tracker" box. */
public final class Hud {
	static final int WIDTH = 112;
	static final int HEIGHT = 30;

	private Hud() {
	}

	public static void render(Game game, GuiGraphicsExtractor g) {
		Minecraft client = Minecraft.getInstance();
		if (game.settings.hud && game.active() && !(client.gui.screen() instanceof HudEditScreen)) {
			draw(game, g);
		}
	}

	static int left(Settings settings, int screenWidth) {
		return Math.round(settings.hudX * Math.max(0, screenWidth - WIDTH * settings.hudScale));
	}

	static int top(Settings settings, int screenHeight) {
		return Math.round(settings.hudY * Math.max(0, screenHeight - HEIGHT * settings.hudScale));
	}

	static void draw(Game game, GuiGraphicsExtractor g) {
		Font font = Minecraft.getInstance().font;
		int done = 0;
		for (Catalog.Entry entry : game.catalog.tracker()) {
			if (game.progress().has(entry.id())) {
				done++;
			}
		}
		int total = game.catalog.tracker().size();

		g.pose().pushMatrix();
		g.pose().translate(left(game.settings, g.guiWidth()), top(game.settings, g.guiHeight()));
		g.pose().scale(game.settings.hudScale, game.settings.hudScale);
		g.fill(0, 0, WIDTH, HEIGHT, 0xB0101014);
		g.outline(0, 0, WIDTH, HEIGHT, 0xFF3A3A44);
		g.text(font, "§lDrop Tracker", 4, 4, 0xFFFFAA00);
		String percent = Draw.percent(done, total);
		g.text(font, percent, WIDTH - 4 - font.width(percent), 4, 0xFFE0E0E0);
		Draw.bar(g, 4, 15, WIDTH - 8, 3, done, total, 0xFF55DD55);
		g.text(font, done + " / " + total + " dropped", 4, 20, 0xFFB8B8C0);
		g.pose().popMatrix();
	}
}
