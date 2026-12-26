package dev.clienttv.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Settings from {@code config/clienttv/config.json}. */
public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Empty to find Chrome, Edge or Brave automatically. */
	public String browserPath = "";
	/** Runs the browser without any window. Some sites may refuse to play. */
	public boolean hideBrowserWindow = false;
	public List<String> browserArguments = List.of();
	public int pictureWidth = 1280;
	public int pictureHeight = 720;
	/** JPEG quality of the picture, 1 to 100. */
	public int pictureQuality = 80;
	/** Distance in blocks at which the sound of a small TV fades out. */
	public double soundRange = 24;
	public int maxTvsOn = 3;

	public static Config load(Path file) {
		Config config = new Config();
		if (Files.exists(file)) {
			try {
				Config read = GSON.fromJson(Files.readString(file), Config.class);
				if (read != null) config = read;
			} catch (IOException | JsonParseException e) {
				ClientTv.LOGGER.error("Could not read {}, using the default settings", file, e);
				return config;
			}
		}
		config.check();
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, GSON.toJson(config));
		} catch (IOException e) {
			ClientTv.LOGGER.error("Could not write {}", file, e);
		}
		return config;
	}

	private void check() {
		if (browserPath == null) browserPath = "";
		if (browserArguments == null) browserArguments = List.of();
		pictureWidth = Math.clamp(pictureWidth, 320, 1920);
		pictureHeight = Math.clamp(pictureHeight, 180, 1080);
		pictureQuality = Math.clamp(pictureQuality, 1, 100);
		soundRange = Double.isFinite(soundRange) ? Math.clamp(soundRange, 4, 128) : 24;
		maxTvsOn = Math.clamp(maxTvsOn, 1, 8);
	}
}
