package dev.droplog.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/** What one SkyBlock profile has collected. */
public final class Progress {
	/** A ticked tracker line. */
	public record Tick(long time, boolean manual) {
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public Map<String, Tick> dropped = new HashMap<>();
	public Map<String, Integer> counts = new HashMap<>();
	public Map<String, Integer> kills = new HashMap<>();

	private transient boolean dirty;

	public int count(String item) {
		return counts.getOrDefault(item, 0);
	}

	public int killCount(String source) {
		return kills.getOrDefault(source, 0);
	}

	public boolean has(String entryId) {
		return dropped.containsKey(entryId);
	}

	/** @return true when the item had not been obtained before */
	public boolean add(String item, int amount) {
		int before = count(item);
		int after = Math.max(0, before + amount);
		if (after == 0) {
			counts.remove(item);
		} else {
			counts.put(item, after);
		}
		dirty = true;
		return before == 0 && after > 0;
	}

	/** @return true when the line was not ticked before */
	public boolean tick(String entryId, boolean manual) {
		boolean added = dropped.putIfAbsent(entryId, new Tick(System.currentTimeMillis(), manual)) == null;
		dirty |= added;
		return added;
	}

	public void untick(String entryId) {
		dirty |= dropped.remove(entryId) != null;
	}

	public void kill(String source) {
		kills.merge(source, 1, Integer::sum);
		dirty = true;
	}

	public void clear() {
		dropped.clear();
		counts.clear();
		kills.clear();
		dirty = true;
	}

	public boolean dirty() {
		return dirty;
	}

	/** Reads a profile file, keeping one backup of it per day. A damaged file is set aside, never overwritten. */
	public static Progress load(Path file) {
		if (!Files.exists(file)) {
			return new Progress();
		}
		try {
			Progress progress = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Progress.class);
			if (progress == null || progress.dropped == null || progress.counts == null || progress.kills == null) {
				throw new JsonParseException("incomplete file");
			}
			backup(file, LocalDate.now().toString());
			return progress;
		} catch (IOException | JsonParseException e) {
			try {
				Files.copy(file, file.resolveSibling(file.getFileName() + ".damaged-" + System.currentTimeMillis()));
			} catch (IOException ignored) {
				throw new IllegalStateException("Cannot read or copy " + file, e);
			}
			return new Progress();
		}
	}

	/** Copies the profile file to backups/, unless a copy with this label already exists. */
	public static void backup(Path file, String label) {
		if (!Files.exists(file)) {
			return;
		}
		try {
			String name = file.getFileName().toString().replaceFirst("\\.json$", "");
			Path copy = file.resolveSibling("backups").resolve(name + "-" + label + ".json");
			if (!Files.exists(copy)) {
				Files.createDirectories(copy.getParent());
				Files.copy(file, copy);
			}
		} catch (IOException e) {
			System.err.println("[DropLog] backup failed: " + e);
		}
	}

	public void save(Path file) {
		try {
			Files.createDirectories(file.getParent());
			Path temp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(temp, GSON.toJson(this), StandardCharsets.UTF_8);
			try {
				Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
			}
			dirty = false;
		} catch (IOException e) {
			System.err.println("[DropLog] save failed: " + e);
		}
	}
}
