package dev.droplog.core;

import java.util.ArrayList;
import java.util.List;

/** Applies a reported drop to both the drop tracker and the collection log. */
public final class Engine {
	/** What a drop unlocked for the first time. */
	public record Unlocks(List<String> logItems, List<Catalog.Entry> entries) {
		public boolean isEmpty() {
			return logItems.isEmpty() && entries.isEmpty();
		}
	}

	private final Catalog catalog;
	private final Ledger ledger = new Ledger();

	public Engine(Catalog catalog) {
		this.catalog = catalog;
	}

	/**
	 * @param item   catalog item id, or null when only the name is known
	 * @param name   in-game name, or null when the id is known
	 * @param rarity colour code of the drop's rarity, or empty
	 */
	public Unlocks drop(Progress progress, String item, String name, String rarity, int amount,
			Ledger.Origin origin, long now) {
		if (item == null && name != null) {
			item = catalog.idForName(name);
		}
		List<String> newItems = new ArrayList<>();
		List<Catalog.Entry> newEntries = new ArrayList<>();
		String key = item != null ? item : Text.norm(name);
		int fresh = ledger.claim(key, amount, origin, now);
		if (fresh <= 0) {
			return new Unlocks(newItems, newEntries);
		}
		if (item != null && catalog.inLog(item) && progress.add(item, fresh)) {
			newItems.add(item);
		}
		List<Catalog.Entry> entries = new ArrayList<>(item != null ? catalog.entriesForItem(item) : List.of());
		if (name != null) {
			for (Catalog.Entry entry : catalog.entriesForName(name)) {
				if (!entries.contains(entry)) {
					entries.add(entry);
				}
			}
		}
		for (Catalog.Entry entry : entries) {
			// pets listed per rarity only count when the rarity is known and matches
			if ((entry.rarity().isEmpty() || entry.rarity().equals(rarity)) && progress.tick(entry.id(), false)) {
				newEntries.add(entry);
			}
		}
		return new Unlocks(newItems, newEntries);
	}

	public void reset() {
		ledger.clear();
	}
}
