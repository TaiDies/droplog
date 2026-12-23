package dev.droplog;

import dev.droplog.core.Catalog;
import dev.droplog.core.Text;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Notices items that appear in the inventory while no menu is open. Anything that happens in a menu
 * (bazaar, auctions, storage, trades) is taken in as the new starting point, never counted.
 */
final class InventoryWatcher {
	record Gain(Items.Found item, int amount) {
	}

	private record Loss(int amount, long time) {
	}

	private Map<String, Integer> baseline;
	private final Map<String, Items.Found> seen = new HashMap<>();
	private final Map<String, Loss> lost = new HashMap<>();
	private final Map<String, Long> ignoredNames = new HashMap<>();
	private long absorbUntil;
	private Object level;

	void reset(long now, long quietMillis) {
		baseline = null;
		absorbUntil = now + quietMillis;
	}

	/** Items with this name are not drops for a while; null means everything, briefly. */
	void ignore(String name, long now) {
		if (name == null) {
			absorbUntil = Math.max(absorbUntil, now + 3_000);
		} else {
			ignoredNames.put(Text.norm(name), now + 10_000);
		}
	}

	List<Gain> poll(Minecraft client, Catalog catalog, long now) {
		List<Gain> gains = new ArrayList<>();
		if (client.player == null) {
			baseline = null;
			return gains;
		}
		if (client.level != level) {
			// a server switch refills the inventory piece by piece
			level = client.level;
			reset(now, 4_000);
		}
		if (client.gui.screen() instanceof AbstractContainerScreen<?>) {
			reset(now, 600);
			return gains;
		}
		Map<String, Integer> current = new HashMap<>();
		Inventory inventory = client.player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			count(catalog, inventory.getItem(slot), current);
		}
		count(catalog, client.player.containerMenu.getCarried(), current);
		if (baseline == null || now < absorbUntil) {
			baseline = current;
			return gains;
		}
		ignoredNames.values().removeIf(until -> until < now);
		for (Map.Entry<String, Integer> stack : current.entrySet()) {
			int delta = stack.getValue() - baseline.getOrDefault(stack.getKey(), 0);
			Loss loss = lost.get(stack.getKey());
			if (delta > 0 && loss != null && now - loss.time() < 60_000) {
				// thrown out and picked up again, or moved off and back
				int returned = Math.min(delta, loss.amount());
				delta -= returned;
				lost.put(stack.getKey(), new Loss(loss.amount() - returned, loss.time()));
			}
			Items.Found item = seen.get(stack.getKey());
			if (delta > 0 && !ignoredNames.containsKey(Text.norm(item.name()))) {
				gains.add(new Gain(item, delta));
			}
		}
		for (Map.Entry<String, Integer> stack : baseline.entrySet()) {
			int delta = stack.getValue() - current.getOrDefault(stack.getKey(), 0);
			if (delta > 0) {
				lost.put(stack.getKey(), new Loss(delta, now));
			}
		}
		baseline = current;
		return gains;
	}

	private void count(Catalog catalog, ItemStack stack, Map<String, Integer> into) {
		Items.Found found = Items.identify(catalog, stack);
		if (found != null) {
			seen.put(found.key(), found);
			into.merge(found.key(), stack.getCount(), Integer::sum);
		}
	}
}
