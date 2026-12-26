package dev.clienttv.browser;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The browser that plays the TVs, one page per TV. It runs with its own profile and is only
 * reachable from this computer. Every method may wait: never call them from the game thread.
 */
public final class BrowserProcess implements AutoCloseable {
	static final Logger LOGGER = LoggerFactory.getLogger("ClientTV");
	/** Far from any monitor: the picture is read from the browser, the window is not meant to be seen. */
	private static final int AWAY = -10_000;

	private final BrowserSettings settings;
	private final Process process;
	private final CdpSocket socket;
	private final int port;
	private final Set<String> pages = ConcurrentHashMap.newKeySet();
	private String unusedPage;

	private BrowserProcess(BrowserSettings settings, Process process, CdpSocket socket, int port) {
		this.settings = settings;
		this.process = process;
		this.socket = socket;
		this.port = port;
	}

	public static BrowserProcess launch(BrowserSettings settings) throws IOException {
		Files.createDirectories(settings.profile());
		Path portFile = settings.profile().resolve("DevToolsActivePort");
		closeLeftover(portFile);
		Files.deleteIfExists(portFile);

		List<String> command = new ArrayList<>(List.of(
				settings.executable().toString(),
				"--user-data-dir=" + settings.profile().toAbsolutePath(),
				"--remote-debugging-port=0",
				"--no-first-run",
				"--no-default-browser-check",
				"--hide-crash-restore-bubble",
				"--autoplay-policy=no-user-gesture-required",
				"--disable-background-timer-throttling",
				"--disable-backgrounding-occluded-windows",
				"--disable-renderer-backgrounding",
				"--disable-features=CalculateNativeWinOcclusion,HardwareMediaKeyHandling,GlobalMediaControls,Translate,BackForwardCache",
				"--window-position=" + AWAY + "," + AWAY,
				"--window-size=" + (settings.width() + 40) + "," + (settings.height() + 160)));
		if (settings.hidden()) command.add("--headless=new");
		command.addAll(settings.arguments());
		command.add("about:blank");

		Process process = new ProcessBuilder(command)
				.redirectErrorStream(true)
				.redirectOutput(ProcessBuilder.Redirect.DISCARD)
				.start();
		try {
			List<String> lines = waitForPort(process, portFile);
			int port = Integer.parseInt(lines.get(0).strip());
			CdpSocket socket = CdpSocket.connect(URI.create("ws://127.0.0.1:" + port + lines.get(1).strip()));
			BrowserProcess browser = new BrowserProcess(settings, process, socket, port);
			browser.prepare();
			return browser;
		} catch (IOException | RuntimeException e) {
			kill(process);
			throw e;
		}
	}

	private static List<String> waitForPort(Process process, Path portFile) throws IOException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(25);
		while (System.nanoTime() < deadline) {
			if (Files.exists(portFile)) {
				List<String> lines = Files.readAllLines(portFile);
				if (lines.size() >= 2) return lines;
			}
			// Some launchers hand over to another process and leave with 0.
			if (!process.isAlive() && process.exitValue() != 0) throw new IOException("The browser stopped with code " + process.exitValue());
			pause(50);
		}
		throw new IOException("The browser did not answer in time");
	}

	/** After a game crash, the previous browser still holds the profile: ask it to leave. */
	private static void closeLeftover(Path portFile) {
		if (!Files.exists(portFile)) return;
		try {
			List<String> lines = Files.readAllLines(portFile);
			if (lines.size() < 2) return;
			try (CdpSocket old = CdpSocket.connect(URI.create("ws://127.0.0.1:" + Integer.parseInt(lines.get(0).strip()) + lines.get(1).strip()))) {
				old.send("Browser.close");
				for (int i = 0; i < 60 && !old.isClosed(); i++) pause(50);
			}
			pause(500);
		} catch (IOException | RuntimeException e) {
			LOGGER.debug("No previous TV browser to close", e);
		}
	}

	private void prepare() throws IOException {
		JsonObject download = new JsonObject();
		download.addProperty("behavior", "deny");
		socket.call("Browser.setDownloadBehavior", download);

		for (JsonElement element : socket.call("Target.getTargets", new JsonObject()).getAsJsonArray("targetInfos")) {
			JsonObject target = element.getAsJsonObject();
			if (target.get("type").getAsString().equals("page")) unusedPage = target.get("targetId").getAsString();
		}

		// A page opened by a page would put a window on the player's desktop.
		socket.on("Target.targetCreated", event -> {
			JsonObject target = event.getAsJsonObject("targetInfo");
			if (target.get("type").getAsString().equals("page") && target.has("openerId")) {
				socket.send("Target.closeTarget", id(target.get("targetId").getAsString()));
			}
		});
		JsonObject discover = new JsonObject();
		discover.addProperty("discover", true);
		socket.call("Target.setDiscoverTargets", discover);
	}

	public synchronized TvPage open(String url, double resumeAt) throws IOException {
		String target = unusedPage;
		unusedPage = null;
		if (target == null) {
			JsonObject create = new JsonObject();
			create.addProperty("url", "about:blank");
			create.addProperty("newWindow", true);
			target = socket.call("Target.createTarget", create).get("targetId").getAsString();
		}
		pages.add(target);
		moveAway(target);
		try {
			CdpSocket connection = CdpSocket.connect(URI.create("ws://127.0.0.1:" + port + "/devtools/page/" + target));
			return new TvPage(this, target, connection, settings, url, resumeAt);
		} catch (IOException e) {
			close(target);
			throw e;
		}
	}

	private void moveAway(String target) {
		if (settings.hidden()) return;
		try {
			int window = socket.call("Browser.getWindowForTarget", id(target)).get("windowId").getAsInt();
			JsonObject bounds = new JsonObject();
			bounds.addProperty("left", AWAY);
			bounds.addProperty("top", AWAY);
			bounds.addProperty("width", settings.width() + 40);
			bounds.addProperty("height", settings.height() + 160);
			JsonObject move = new JsonObject();
			move.addProperty("windowId", window);
			move.add("bounds", bounds);
			socket.call("Browser.setWindowBounds", move);
		} catch (IOException e) {
			LOGGER.debug("Could not move the browser window", e);
		}
	}

	void close(String target) {
		pages.remove(target);
		// Closing the last window ends the browser on some systems only, so do it for all of them.
		if (pages.isEmpty()) close();
		else socket.send("Target.closeTarget", id(target));
	}

	public boolean isAlive() {
		return !socket.isClosed();
	}

	@Override
	public void close() {
		if (!socket.isClosed()) {
			socket.send("Browser.close");
			for (int i = 0; i < 60 && !socket.isClosed(); i++) pause(50);
			socket.close();
		}
		try {
			if (!process.waitFor(2, TimeUnit.SECONDS)) kill(process);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			kill(process);
		}
	}

	private static void kill(Process process) {
		process.descendants().forEach(ProcessHandle::destroyForcibly);
		process.destroyForcibly();
	}

	private static JsonObject id(String target) {
		JsonObject params = new JsonObject();
		params.addProperty("targetId", target);
		return params;
	}

	private static void pause(long milliseconds) {
		try {
			Thread.sleep(milliseconds);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
