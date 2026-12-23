package dev.droplog.ui;

import dev.droplog.Game;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Drag the HUD box to move it, scroll to resize it. */
public final class HudEditScreen extends Screen {
	private final Game game;
	private final Screen parent;
	private boolean dragging;
	private double grabX;
	private double grabY;

	public HudEditScreen(Game game, Screen parent) {
		super(Component.literal("Move the drop tracker"));
		this.game = game;
		this.parent = parent;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		g.fill(0, 0, width, height, 0x60000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		Hud.draw(game, g);
		g.centeredText(font, "Drag to move • Scroll to resize • Right-click to reset • Esc to finish",
				width / 2, height / 2, 0xFFFFFFFF);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == 1) {
			game.settings.hudX = 1f;
			game.settings.hudY = 0.02f;
			game.settings.hudScale = 1f;
			return true;
		}
		int x = Hud.left(game.settings, width);
		int y = Hud.top(game.settings, height);
		int boxWidth = Math.round(Hud.WIDTH * game.settings.hudScale);
		int boxHeight = Math.round(Hud.HEIGHT * game.settings.hudScale);
		if (Draw.inside(event.x(), event.y(), x, y, boxWidth, boxHeight)) {
			dragging = true;
			grabX = event.x() - x;
			grabY = event.y() - y;
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (!dragging) {
			return false;
		}
		float freeWidth = width - Hud.WIDTH * game.settings.hudScale;
		float freeHeight = height - Hud.HEIGHT * game.settings.hudScale;
		game.settings.hudX = Math.clamp((float) (event.x() - grabX) / Math.max(1, freeWidth), 0f, 1f);
		game.settings.hudY = Math.clamp((float) (event.y() - grabY) / Math.max(1, freeHeight), 0f, 1f);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		dragging = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		game.settings.hudScale = Math.clamp(game.settings.hudScale + (float) scrollY * 0.1f, 0.5f, 3f);
		return true;
	}

	@Override
	public void onClose() {
		game.saveSettings();
		minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
