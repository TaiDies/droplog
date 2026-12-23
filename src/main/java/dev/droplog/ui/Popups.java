package dev.droplog.ui;

import dev.droplog.Game;
import dev.droplog.Items;
import dev.droplog.core.Catalog;
import dev.droplog.core.Engine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.Deque;

/** The "Collection Log" toast and, under it, the big new-drop banner. */
public final class Popups {
	private static final long SHOWN = 6_000;
	private static final long SLIDE = 250;

	private record Toast(ItemStack icon, String name, String source) {
	}

	private record Banner(String name, int color, String detail, String total) {
	}

	/** One queue of popups; the head is on screen. */
	private static final class Lane<T> {
		private final Deque<T> waiting = new ArrayDeque<>();
		private long since;

		void add(T popup) {
			if (waiting.size() < 8) {
				waiting.add(popup);
			}
		}

		T current(long now) {
			if (since != 0 && now - since > SHOWN) {
				waiting.poll();
				since = 0;
			}
			if (since == 0 && !waiting.isEmpty()) {
				since = now;
			}
			return waiting.peek();
		}

		/** 0 when hidden, 1 when fully shown. */
		float visibility(long now) {
			long age = now - since;
			return Math.clamp(Math.min(age, SHOWN - age) / (float) SLIDE, 0f, 1f);
		}
	}

	private static final Lane<Toast> TOASTS = new Lane<>();
	private static final Lane<Banner> BANNERS = new Lane<>();

	private Popups() {
	}

	public static void show(Game game, Engine.Unlocks unlocks) {
		if (game.settings.toasts && !unlocks.logItems().isEmpty()) {
			Items.clearIcons();
			for (String id : unlocks.logItems()) {
				Catalog.Source source = game.catalog.sourceOf(id);
				TOASTS.add(new Toast(Items.icon(game.catalog, id), game.catalog.item(id).name(), source.source()));
			}
			play(game, SoundEvents.UI_TOAST_IN);
		}
		if (game.settings.banner && !unlocks.entries().isEmpty()) {
			Catalog.Entry entry = unlocks.entries().getFirst();
			long done = game.catalog.tracker().stream().filter(e -> game.progress().has(e.id())).count();
			Catalog.Item item = entry.items().isEmpty() ? null : game.catalog.item(entry.items().getFirst());
			String name = entry.items().size() == 1 && item != null ? item.name() : entry.name();
			int color = item == null ? 0xFFFFAA00 : Draw.rarity(item.color());
			String more = unlocks.entries().size() > 1 ? " (+" + (unlocks.entries().size() - 1) + " more)" : "";
			BANNERS.add(new Banner(name, color, Draw.path(entry) + " • " + entry.chance() + more,
					done + " / " + game.catalog.tracker().size() + " drops"));
			play(game, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE);
		}
	}

	private static void play(Game game, SoundEvent sound) {
		if (game.settings.sound) {
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, 1f));
		}
	}

	public static void render(GuiGraphicsExtractor g) {
		Font font = Minecraft.getInstance().font;
		long now = System.currentTimeMillis();
		int top = 4;
		Toast toast = TOASTS.current(now);
		if (toast != null) {
			int width = Math.max(150, 36 + Math.max(font.width(toast.name()), font.width(toast.source())));
			int x = (g.guiWidth() - width) / 2;
			int y = top - Math.round((1 - TOASTS.visibility(now)) * 44);
			g.fill(x, y, x + width, y + 36, 0xF0453A2B);
			g.outline(x, y, width, 36, 0xFF1A140D);
			g.outline(x + 1, y + 1, width - 2, 34, 0xFF736450);
			g.item(toast.icon(), x + 8, y + 10);
			g.text(font, "Collection Log", x + 30, y + 5, 0xFFFF981F);
			g.text(font, toast.name(), x + 30, y + 15, 0xFFFFFFFF);
			g.text(font, toast.source(), x + 30, y + 25, 0xFFB0A894);
			top += 40;
		}
		Banner banner = BANNERS.current(now);
		if (banner != null) {
			float shown = BANNERS.visibility(now);
			int alpha = Math.round(shown * 255);
			if (alpha < 8) {
				return;
			}
			int width = Math.max(170, 16 + Math.max(font.width("§l" + banner.name()) * 2, font.width(banner.detail())));
			int x = (g.guiWidth() - width) / 2;
			int edge = alpha << 24 | (banner.color() & 0xFFFFFF);
			g.fill(x, top, x + width, top + 44, Math.round(shown * 0xC0) << 24 | 0x101018);
			g.fill(x, top, x + width, top + 1, edge);
			g.fill(x, top + 43, x + width, top + 44, edge);
			g.pose().pushMatrix();
			g.pose().translate(g.guiWidth() / 2f, top + 5);
			g.pose().scale(2f, 2f);
			g.centeredText(font, "§l" + banner.name(), 0, 0, edge);
			g.pose().popMatrix();
			g.centeredText(font, banner.detail(), g.guiWidth() / 2, top + 23, alpha << 24 | 0xC8C8D0);
			g.centeredText(font, banner.total(), g.guiWidth() / 2, top + 33, alpha << 24 | 0xFFDD55);
		}
	}
}
