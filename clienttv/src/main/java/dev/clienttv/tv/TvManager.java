package dev.clienttv.tv;

import dev.clienttv.browser.BrowserLocator;
import dev.clienttv.browser.BrowserProcess;
import dev.clienttv.browser.BrowserSettings;
import dev.clienttv.browser.TvPage;
import dev.clienttv.browser.WebAddress;
import dev.clienttv.client.ClientTv;
import dev.clienttv.client.Config;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The TVs around the player and the browser that plays them. Game thread only unless noted. */
public final class TvManager {
	/** Beyond this distance the picture stops being sent and drawn. */
	public static final double VIEW_DISTANCE = 96;
	private static final int SYNC_TICKS = 5;

	private final Config config;
	private final Path browserProfile;
	private final TvStore store;
	private final Map<Tv, TvPlayer> players = new LinkedHashMap<>();
	private final Map<Tv, Component> messages = new LinkedHashMap<>();
	private final ExecutorService browserThread = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "Client TV browser");
		thread.setDaemon(true);
		return thread;
	});
	/** Used by the browser thread only. */
	private BrowserProcess browser;
	private String place;
	private int ticks;

	public TvManager(Config config, Path configDirectory, Path browserProfile) {
		this.config = config;
		this.browserProfile = browserProfile;
		this.store = new TvStore(configDirectory.resolve("tvs.json"));
	}

	public List<Tv> tvs() {
		return place == null ? List.of() : store.at(place);
	}

	public TvPlayer player(Tv tv) {
		return players.get(tv);
	}

	public Collection<TvPlayer> players() {
		return players.values();
	}

	public boolean isOn(Tv tv) {
		return players.containsKey(tv);
	}

	/** Why a TV turned itself off, or null. */
	public Component message(Tv tv) {
		return messages.get(tv);
	}

	public void add(Tv tv) {
		if (place == null) return;
		store.at(place).add(tv);
		store.save();
	}

	public void remove(Tv tv) {
		turnOff(tv);
		messages.remove(tv);
		tvs().remove(tv);
		store.save();
	}

	public void save() {
		store.save();
	}

	// Playback

	public void turnOn(Tv tv) {
		if (players.containsKey(tv)) return;
		messages.remove(tv);
		if (players.size() >= config.maxTvsOn) {
			messages.put(tv, Component.translatable("clienttv.message.too_many", config.maxTvsOn));
			return;
		}
		TvPlayer player = new TvPlayer(tv);
		players.put(tv, player);
		String url = WebAddress.isWeb(tv.url) ? tv.url : WebAddress.HOME;
		double resumeAt = tv.time;
		browserThread.execute(() -> {
			try {
				TvPage page = browser().open(url, resumeAt);
				if (!player.ready(page)) page.close();
			} catch (IOException | RuntimeException e) {
				ClientTv.LOGGER.error("Could not start the TV", e);
				Component message = e instanceof BrowserMissingException
						? Component.translatable("clienttv.message.no_browser")
						: Component.translatable("clienttv.message.browser_failed");
				Minecraft.getInstance().execute(() -> {
					if (players.remove(tv, player)) {
						player.stop();
						messages.put(tv, message);
					}
				});
			}
		});
	}

	public void turnOff(Tv tv) {
		TvPlayer player = players.remove(tv);
		if (player == null) return;
		player.remember();
		store.save();
		close(player);
	}

	private void close(TvPlayer player) {
		TvPage page = player.stop();
		if (page != null) browserThread.execute(page::close);
	}

	public void open(Tv tv, String input) {
		String url = WebAddress.parse(input);
		tv.url = url;
		tv.time = 0;
		TvPlayer player = players.get(tv);
		if (player == null) turnOn(tv);
		else if (player.page() != null) player.page().navigate(url);
	}

	/** Browser thread only. */
	private BrowserProcess browser() throws IOException {
		if (browser != null && browser.isAlive()) return browser;
		Path executable = BrowserLocator.find(config.browserPath).orElseThrow(BrowserMissingException::new);
		ClientTv.LOGGER.info("Starting {}", executable.getFileName());
		browser = BrowserProcess.launch(new BrowserSettings(executable, browserProfile, config.hideBrowserWindow,
				config.pictureWidth, config.pictureHeight, config.pictureQuality, config.browserArguments));
		return browser;
	}

	private static final class BrowserMissingException extends IOException {
		private BrowserMissingException() {
			super("No supported browser was found");
		}
	}

	// World

	public void tick(Minecraft client) {
		String current = placeOf(client);
		if (current == null ? place != null : !current.equals(place)) {
			turnAllOff();
			messages.clear();
			place = current;
		}
		if (place == null || client.player == null || ++ticks % SYNC_TICKS != 0) return;

		Vec3 ears = client.player.getEyePosition();
		float gameVolume = client.options.getSoundSourceVolume(SoundSource.MASTER) * client.options.getSoundSourceVolume(SoundSource.RECORDS);
		for (TvPlayer player : List.copyOf(players.values())) {
			TvPage page = player.page();
			if (page == null) continue;
			Tv tv = player.tv;
			if (!page.isAlive()) {
				players.remove(tv);
				player.remember();
				close(player);
				messages.put(tv, Component.translatable("clienttv.message.browser_closed"));
				continue;
			}
			double distance = ears.distanceTo(tv.center());
			page.setStreaming(distance < VIEW_DISTANCE);
			page.sync(tv.volume * gameVolume * loudness(tv, distance), tv.fill);
			Boolean fill = page.takeFillRequest();
			if (fill != null) tv.fill = fill;
		}
	}

	private double loudness(Tv tv, double distance) {
		double near = tv.width + 2;
		double far = Math.max(near + 1, config.soundRange + tv.width * 2);
		double fade = Math.clamp((far - distance) / (far - near), 0, 1);
		return fade * fade;
	}

	/** Null outside of a world. */
	private static String placeOf(Minecraft client) {
		if (client.level == null) return null;
		String world;
		ServerData server = client.getCurrentServer();
		if (client.getSingleplayerServer() != null) {
			world = "world:" + client.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
		} else if (server != null) {
			world = server.isRealm() ? "realm:" + server.name : "server:" + server.ip.toLowerCase(java.util.Locale.ROOT);
		} else {
			world = "server:unknown";
		}
		return world + "|" + client.level.dimension().identifier();
	}

	private void turnAllOff() {
		for (TvPlayer player : List.copyOf(players.values())) {
			player.remember();
			close(player);
		}
		if (!players.isEmpty()) store.save();
		players.clear();
	}

	/** Leaves no browser behind when the game closes. */
	public void shutdown() {
		turnAllOff();
		browserThread.execute(() -> {
			if (browser != null) browser.close();
		});
		browserThread.shutdown();
		try {
			if (!browserThread.awaitTermination(8, TimeUnit.SECONDS)) browserThread.shutdownNow();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	// Aiming

	/** The closest TV on the line of sight, unless a block or an entity is in front of it. */
	public Tv.Hit lookedAt(Minecraft client, double reach) {
		if (client.player == null) return null;
		Vec3 eye = client.player.getEyePosition();
		Vec3 direction = client.player.getViewVector(1);
		double limit = reach;
		if (client.hitResult != null && client.hitResult.getType() != HitResult.Type.MISS) {
			limit = Math.min(limit, client.hitResult.getLocation().distanceTo(eye) + 0.01);
		}
		Tv.Hit closest = null;
		for (Tv tv : tvs()) {
			Tv.Hit hit = tv.raycast(eye, direction);
			if (hit != null && hit.distance() <= limit) {
				closest = hit;
				limit = hit.distance();
			}
		}
		return closest;
	}

	public Tv nearest(Vec3 position, double reach) {
		Tv nearest = null;
		double limit = reach;
		for (Tv tv : tvs()) {
			double distance = tv.center().distanceTo(position);
			if (distance <= limit) {
				nearest = tv;
				limit = distance;
			}
		}
		return nearest;
	}
}
