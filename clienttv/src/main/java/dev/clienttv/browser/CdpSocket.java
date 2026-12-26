package dev.clienttv.browser;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** One Chrome DevTools Protocol connection, to the browser itself or to one page. */
final class CdpSocket implements WebSocket.Listener, AutoCloseable {
	private static final HttpClient HTTP = HttpClient.newBuilder()
			.proxy(HttpClient.Builder.NO_PROXY)
			.connectTimeout(Duration.ofSeconds(5))
			.build();

	private final Map<Integer, CompletableFuture<JsonObject>> pending = new ConcurrentHashMap<>();
	private final Map<String, Consumer<JsonObject>> listeners = new ConcurrentHashMap<>();
	private final AtomicInteger ids = new AtomicInteger();
	private final StringBuilder incoming = new StringBuilder();
	private CompletableFuture<?> lastSend = CompletableFuture.completedFuture(null);
	private WebSocket socket;
	private volatile boolean closed;
	private volatile Runnable onClose = () -> { };

	private CdpSocket() {
	}

	static CdpSocket connect(URI address) throws IOException {
		CdpSocket connection = new CdpSocket();
		try {
			connection.socket = HTTP.newWebSocketBuilder().buildAsync(address, connection).get(6, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("Interrupted while connecting to the browser", e);
		} catch (Exception e) {
			throw new IOException("Cannot connect to the browser", e);
		}
		return connection;
	}

	void on(String event, Consumer<JsonObject> listener) {
		listeners.put(event, listener);
	}

	void onClose(Runnable action) {
		onClose = action;
		if (closed) action.run();
	}

	CompletableFuture<JsonObject> send(String method) {
		return send(method, new JsonObject());
	}

	CompletableFuture<JsonObject> send(String method, JsonObject params) {
		if (closed) return CompletableFuture.failedFuture(new IOException("Browser connection closed"));
		int id = ids.incrementAndGet();
		JsonObject message = new JsonObject();
		message.addProperty("id", id);
		message.addProperty("method", method);
		message.add("params", params);
		CompletableFuture<JsonObject> answer = new CompletableFuture<JsonObject>().orTimeout(15, TimeUnit.SECONDS);
		pending.put(id, answer);
		answer.whenComplete((result, error) -> pending.remove(id));
		String text = message.toString();
		// A WebSocket accepts one outgoing message at a time.
		synchronized (this) {
			lastSend = lastSend.handle((ignored, error) -> null).thenCompose(ignored -> socket.sendText(text, true));
			lastSend.exceptionally(error -> {
				answer.completeExceptionally(error);
				return null;
			});
		}
		return answer;
	}

	/** Sends a command and waits. Never call from the game thread. */
	JsonObject call(String method, JsonObject params) throws IOException {
		try {
			return send(method, params).get(15, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException(method + " interrupted", e);
		} catch (Exception e) {
			throw new IOException(method + " failed: " + (e.getCause() == null ? e : e.getCause()).getMessage(), e);
		}
	}

	@Override
	public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
		incoming.append(data);
		if (last) {
			String text = incoming.toString();
			incoming.setLength(0);
			try {
				receive(JsonParser.parseString(text).getAsJsonObject());
			} catch (RuntimeException e) {
				BrowserProcess.LOGGER.warn("Unexpected message from the browser", e);
			}
		}
		webSocket.request(1);
		return null;
	}

	private void receive(JsonObject message) {
		JsonElement id = message.get("id");
		if (id == null) {
			Consumer<JsonObject> listener = listeners.get(message.get("method").getAsString());
			if (listener != null) listener.accept(message.getAsJsonObject("params"));
			return;
		}
		CompletableFuture<JsonObject> answer = pending.get(id.getAsInt());
		if (answer == null) return;
		if (message.has("error")) {
			answer.completeExceptionally(new IOException(message.getAsJsonObject("error").get("message").getAsString()));
		} else {
			answer.complete(message.getAsJsonObject("result"));
		}
	}

	@Override
	public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
		disconnected();
		return null;
	}

	@Override
	public void onError(WebSocket webSocket, Throwable error) {
		disconnected();
	}

	private void disconnected() {
		if (closed) return;
		closed = true;
		pending.values().forEach(answer -> answer.completeExceptionally(new IOException("Browser connection closed")));
		onClose.run();
	}

	boolean isClosed() {
		return closed;
	}

	@Override
	public void close() {
		closed = true;
		if (socket != null) socket.abort();
		pending.values().forEach(answer -> answer.completeExceptionally(new IOException("Browser connection closed")));
	}
}
