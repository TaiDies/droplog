package dev.droplog.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Stops one drop being counted twice when the game reports it in two ways,
 * for example a "RARE DROP!" line followed by the item landing in the inventory.
 */
public final class Ledger {
	public enum Origin {
		CHAT, INVENTORY, SACK
	}

	/**
	 * How long after a report of kind {@code earlier} one of kind {@code later} may still be about the same
	 * item. The drop message comes first; the pickup follows, and the sack summary can lag 30 seconds.
	 */
	private static long window(Origin later, Origin earlier) {
		if (earlier == Origin.CHAT) {
			return later == Origin.SACK ? 35_000 : later == Origin.INVENTORY ? 15_000 : 0;
		}
		// now and then the item lands just before its message
		return later == Origin.CHAT ? 3_000 : 0;
	}

	private static final class Credit {
		final String key;
		final Origin origin;
		final long time;
		int amount;

		Credit(String key, Origin origin, long time, int amount) {
			this.key = key;
			this.origin = origin;
			this.time = time;
			this.amount = amount;
		}
	}

	private final List<Credit> credits = new ArrayList<>();

	/** @return how many of this report are new, after matching it against other kinds of report */
	public int claim(String key, int amount, Origin origin, long now) {
		credits.removeIf(c -> now - c.time > 35_000 || c.amount <= 0);
		int left = amount;
		for (Credit credit : credits) {
			if (left == 0) {
				break;
			}
			if (credit.key.equals(key) && now - credit.time <= window(origin, credit.origin)) {
				int used = Math.min(left, credit.amount);
				credit.amount -= used;
				left -= used;
			}
		}
		if (left > 0) {
			credits.add(new Credit(key, origin, now, left));
		}
		return left;
	}

	public void clear() {
		credits.clear();
	}
}
