package dev.clienttv.browser;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

/** One web page shown by one TV. Apart from {@link #close()}, methods return at once. */
public final class TvPage {
	private static final String SCRIPT = readScript();

	private final BrowserProcess browser;
	private final String target;
	private final CdpSocket socket;
	private final BrowserSettings settings;
	private final AtomicReference<Frame> latest = new AtomicReference<>();
	private volatile PageStatus status = PageStatus.EMPTY;
	private volatile Boolean fillRequest;
	private volatile boolean streaming;
	private volatile boolean closed;
	private volatile double resumeAt;
	private volatile long frames;

	TvPage(BrowserProcess browser, String target, CdpSocket socket, BrowserSettings settings, String url, double resumeAt) throws IOException {
		this.browser = browser;
		this.target = target;
		this.socket = socket;
		this.settings = settings;
		this.resumeAt = resumeAt;

		socket.on("Page.screencastFrame", this::receiveFrame);
		// Nobody can see or answer these dialogs.
		socket.on("Page.javascriptDialogOpening", event -> {
			JsonObject answer = new JsonObject();
			answer.addProperty("accept", event.get("type").getAsString().equals("beforeunload"));
			socket.send("Page.handleJavaScriptDialog", answer);
		});
		socket.call("Page.enable", new JsonObject());

		JsonObject script = new JsonObject();
		script.addProperty("source", SCRIPT);
		socket.call("Page.addScriptToEvaluateOnNewDocument", script);

		JsonObject screen = new JsonObject();
		screen.addProperty("width", settings.width());
		screen.addProperty("height", settings.height());
		screen.addProperty("deviceScaleFactor", 1);
		screen.addProperty("mobile", false);
		socket.call("Emulation.setDeviceMetricsOverride", screen);

		if (settings.hidden()) hideHeadlessName();
		setStreaming(true);
		navigate(url);
	}

	/** Some sites refuse browsers that announce they have no window. */
	private void hideHeadlessName() throws IOException {
		String agent = socket.call("Browser.getVersion", new JsonObject()).get("userAgent").getAsString();
		JsonObject override = new JsonObject();
		override.addProperty("userAgent", agent.replace("HeadlessChrome", "Chrome"));
		socket.call("Emulation.setUserAgentOverride", override);
	}

	private void receiveFrame(JsonObject event) {
		Frame frame = closed ? null : Frame.decode(Base64.getDecoder().decode(event.get("data").getAsString()));
		if (frame != null) {
			Frame unread = latest.getAndSet(frame);
			if (unread != null) unread.free();
			frames++;
			if (closed) freeLatest();
		}
		// Answering after decoding keeps the browser from sending more than we can show.
		JsonObject acknowledge = new JsonObject();
		acknowledge.add("sessionId", event.get("sessionId"));
		socket.send("Page.screencastFrameAck", acknowledge);
	}

	/** The newest picture, once. The caller must free it. */
	public Frame takeFrame() {
		return latest.getAndSet(null);
	}

	public long frameCount() {
		return frames;
	}

	public PageStatus status() {
		return status;
	}

	/** Set when the page's own "full screen" button was used, then cleared. */
	public Boolean takeFillRequest() {
		Boolean request = fillRequest;
		fillRequest = null;
		return request;
	}

	/** Sends the TV's settings to the page and asks for its state. */
	public void sync(double volume, boolean fill) {
		String resume = "";
		double position = resumeAt;
		if (position > 0) resume = "__clientTv.resumeAt(" + number(position) + ");";
		run("window.__clientTv && location.href !== 'about:blank' ? (() => {" + resume
				+ "return __clientTv.sync(" + number(volume) + "," + fill + ")})() : null", answer -> {
			resumeAt = 0;
			JsonObject state = JsonParser.parseString(answer).getAsJsonObject();
			status = new PageStatus(
					state.get("url").getAsString(), state.get("title").getAsString(), state.get("video").getAsBoolean(),
					state.get("paused").getAsBoolean(), state.get("time").getAsDouble(), state.get("duration").getAsDouble());
			if (!state.get("fillRequest").isJsonNull()) fillRequest = state.get("fillRequest").getAsBoolean();
		});
	}

	public void navigate(String url) {
		if (!WebAddress.isWeb(url)) return;
		JsonObject params = new JsonObject();
		params.addProperty("url", url);
		socket.send("Page.navigate", params);
	}

	public void back() {
		run("history.back()", answer -> { });
	}

	public void togglePlay() {
		control("toggle()");
	}

	public void play() {
		control("play()");
	}

	public void pause() {
		control("pause()");
	}

	public void seekBy(double seconds) {
		control("seekBy(" + number(seconds) + ")");
	}

	public void seekTo(double seconds) {
		control("seekTo(" + number(seconds) + ")");
	}

	private void control(String call) {
		run("window.__clientTv && __clientTv." + call, answer -> { });
	}

	/** Stops sending pictures while nobody can see the TV. */
	public void setStreaming(boolean enabled) {
		if (enabled == streaming) return;
		streaming = enabled;
		if (!enabled) {
			socket.send("Page.stopScreencast");
			return;
		}
		JsonObject params = new JsonObject();
		params.addProperty("format", "jpeg");
		params.addProperty("quality", settings.quality());
		params.addProperty("maxWidth", settings.width());
		params.addProperty("maxHeight", settings.height());
		params.addProperty("everyNthFrame", 1);
		socket.send("Page.startScreencast", params);
	}

	/** Position from 0 to 1 across the screen. */
	public void mouse(String type, double x, double y, int buttons, int clicks) {
		JsonObject event = mouseEvent(type, x, y);
		if (!type.equals("mouseMoved")) {
			event.addProperty("button", "left");
			event.addProperty("clickCount", clicks);
		}
		event.addProperty("buttons", buttons);
		socket.send("Input.dispatchMouseEvent", event);
	}

	public void scroll(double x, double y, double amount) {
		JsonObject event = mouseEvent("mouseWheel", x, y);
		event.addProperty("deltaX", 0);
		event.addProperty("deltaY", -amount * 120);
		socket.send("Input.dispatchMouseEvent", event);
	}

	private JsonObject mouseEvent(String type, double x, double y) {
		JsonObject event = new JsonObject();
		event.addProperty("type", type);
		event.addProperty("x", Math.clamp(x, 0, 1) * (settings.width() - 1));
		event.addProperty("y", Math.clamp(y, 0, 1) * (settings.height() - 1));
		return event;
	}

	public void type(String text) {
		JsonObject params = new JsonObject();
		params.addProperty("text", text);
		socket.send("Input.insertText", params);
	}

	/** Presses and releases a named key such as {@code Enter}. */
	public void key(String key, int code) {
		JsonObject down = new JsonObject();
		down.addProperty("type", key.equals("Enter") ? "keyDown" : "rawKeyDown");
		down.addProperty("key", key);
		down.addProperty("code", key);
		down.addProperty("windowsVirtualKeyCode", code);
		if (key.equals("Enter")) down.addProperty("text", "\r");
		socket.send("Input.dispatchKeyEvent", down);
		JsonObject up = down.deepCopy();
		up.addProperty("type", "keyUp");
		up.remove("text");
		socket.send("Input.dispatchKeyEvent", up);
	}

	private void run(String expression, java.util.function.Consumer<String> onAnswer) {
		JsonObject params = new JsonObject();
		params.addProperty("expression", expression);
		params.addProperty("returnByValue", true);
		params.addProperty("userGesture", true);
		socket.send("Runtime.evaluate", params).thenAccept(result -> {
			JsonObject value = result.getAsJsonObject("result");
			if (value.has("value") && value.get("value").isJsonPrimitive()) onAnswer.accept(value.get("value").getAsString());
		}).exceptionally(error -> {
			// Normal while a page is loading.
			BrowserProcess.LOGGER.debug("Page did not answer", error);
			return null;
		});
	}

	public boolean isAlive() {
		return !closed && !socket.isClosed();
	}

	public void close() {
		closed = true;
		socket.close();
		freeLatest();
		browser.close(target);
	}

	private void freeLatest() {
		Frame unread = latest.getAndSet(null);
		if (unread != null) unread.free();
	}

	private static String number(double value) {
		return String.format(Locale.ROOT, "%.3f", value);
	}

	private static String readScript() {
		try (InputStream stream = TvPage.class.getResourceAsStream("/assets/clienttv/browser/page.js")) {
			if (stream == null) throw new IOException("page.js is missing from the mod");
			return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}
}
