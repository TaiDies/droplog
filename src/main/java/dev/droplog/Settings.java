package dev.droplog;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class Settings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public boolean hud = true;
	/** HUD position as a fraction of the free screen space, so it survives resizing. */
	public float hudX = 1f;
	public float hudY = 0.02f;
	public float hudScale = 1f;
	public boolean toasts = true;
	public boolean banner = true;
	public boolean sound = true;
	public boolean inventoryDetection = true;
	/** Detect drops outside SkyBlock too; for testing. */
	public boolean everywhere = false;
	/** Write received system messages to chat-debug.log. */
	public boolean debug = false;
	public String profile = "default";

	static Settings load(Path file) {
		try {
			if (Files.exists(file)) {
				Settings settings = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Settings.class);
				if (settings != null) {
					return settings;
				}
			}
		} catch (IOException | JsonParseException e) {
			System.err.println("[DropLog] settings not readable, using defaults: " + e);
		}
		return new Settings();
	}

	void save(Path file) {
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
		} catch (IOException e) {
			System.err.println("[DropLog] settings not saved: " + e);
		}
	}
}
