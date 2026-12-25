package dev.ultimatechess.core.protocol;

import com.google.gson.JsonParseException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Client side of a connection to a chess server. Messages are sent one after the other, incoming
 * frames are decoded and handed to the {@link Listener}, and a ping every few seconds measures the
 * latency and notices dead connections.
 */
public final class ServerConnection implements AutoCloseable {
    /** Receives events on network threads; implementations hand them over to their own thread. */
    public interface Listener {
        void onOpen();

        void onMessage(ServerMessage message);

        /** Called exactly once, also when the connection could not be established. */
        void onClosed(String reason);
    }

    private static final long PING_SECONDS = 10;
    private static final long TIMEOUT_MILLIS = 35_000;

    private final Listener listener;
    private final HttpClient http;
    private final ScheduledExecutorService timer;
    private final Deque<String> outgoing = new ArrayDeque<>();
    private final StringBuilder incoming = new StringBuilder();
    private volatile WebSocket socket;
    private boolean sending;
    private boolean closed;
    private volatile long lastSeen = System.nanoTime();
    private volatile int latency = -1;

    public ServerConnection(Listener listener) {
        this.listener = listener;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
        this.timer = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "Chess server ping");
            t.setDaemon(true);
            return t;
        });
    }

    /** Turns "chess.example.com", "host:port" or a full ws/wss address into a URI. */
    public static URI parseAddress(String text, int defaultPort) {
        String s = text.trim();
        if (s.isEmpty()) {
            throw new IllegalArgumentException("Enter a server address first.");
        }
        boolean local = s.matches("(ws://)?(localhost|127\\.\\d+\\.\\d+\\.\\d+|10\\..*|192\\.168\\..*|172\\.(1[6-9]|2\\d|3[01])\\..*|\\[.*].*)(:\\d+)?/?.*");
        if (!s.contains("://")) {
            // Public servers are expected to use TLS; only addresses in the local network default to plain text.
            boolean plain = local || s.matches(".*:\\d+");
            s = (plain ? "ws://" : "wss://") + s;
        }
        URI uri;
        try {
            uri = URI.create(s);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("This is not a valid server address.");
        }
        if (uri.getHost() == null || !uri.getScheme().equals("ws") && !uri.getScheme().equals("wss")) {
            throw new IllegalArgumentException("This is not a valid server address.");
        }
        if (uri.getPort() < 0 && uri.getScheme().equals("ws")) {
            uri = URI.create("ws://" + uri.getHost() + ":" + defaultPort + (uri.getRawPath() == null ? "" : uri.getRawPath()));
        }
        return uri;
    }

    public void connect(URI uri) {
        http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(8)).buildAsync(uri, new Handler()).whenComplete((ws, error) -> {
            if (error != null) {
                Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
                String text = cause.getMessage();
                finish("The server cannot be reached" + (text == null || text.isBlank() ? "." : " (" + text + ")."));
            }
        });
    }

    /** Round trip time in milliseconds, or -1 before the first measurement. */
    public int latency() {
        return latency;
    }

    public void send(ClientMessage message) {
        String text = Protocol.encode(message);
        synchronized (outgoing) {
            if (closed || socket == null) {
                return;
            }
            outgoing.add(text);
            if (sending) {
                return;
            }
            sending = true;
        }
        pump();
    }

    private void pump() {
        String next;
        synchronized (outgoing) {
            next = outgoing.poll();
            if (next == null || closed) {
                sending = false;
                return;
            }
        }
        socket.sendText(next, true).whenComplete((ws, error) -> {
            if (error != null) {
                finish("The connection was lost.");
            } else {
                pump();
            }
        });
    }

    private void ping() {
        if (System.nanoTime() - lastSeen > TIMEOUT_MILLIS * 1_000_000) {
            finish("The server does not answer anymore.");
            return;
        }
        send(new ClientMessage.Ping(System.nanoTime() / 1_000_000));
    }

    private void finish(String reason) {
        synchronized (outgoing) {
            if (closed) {
                return;
            }
            closed = true;
            outgoing.clear();
        }
        timer.shutdownNow();
        WebSocket ws = socket;
        if (ws != null) {
            ws.abort();
        }
        listener.onClosed(reason);
    }

    @Override
    public void close() {
        WebSocket ws = socket;
        if (ws != null && !ws.isOutputClosed()) {
            ws.sendClose(WebSocket.NORMAL_CLOSURE, "").orTimeout(1, TimeUnit.SECONDS).whenComplete((w, e) -> finish("Disconnected."));
        } else {
            finish("Disconnected.");
        }
    }

    private final class Handler implements WebSocket.Listener {
        @Override
        public void onOpen(WebSocket ws) {
            synchronized (outgoing) {
                if (closed) {
                    ws.abort();
                    return;
                }
                socket = ws;
            }
            lastSeen = System.nanoTime();
            timer.scheduleWithFixedDelay(ServerConnection.this::ping, 1, PING_SECONDS, TimeUnit.SECONDS);
            listener.onOpen();
            ws.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            lastSeen = System.nanoTime();
            if (incoming.length() + data.length() > Protocol.MAX_SERVER_FRAME) {
                finish("The server sent too much data.");
                return null;
            }
            incoming.append(data);
            if (last) {
                String text = incoming.toString();
                incoming.setLength(0);
                try {
                    ServerMessage message = Protocol.decodeServer(text);
                    if (message instanceof ServerMessage.Pong p) {
                        latency = (int) Math.max(0, System.nanoTime() / 1_000_000 - p.time());
                    } else {
                        listener.onMessage(message);
                    }
                } catch (JsonParseException e) {
                    // Messages of a newer server version are ignored.
                }
            }
            ws.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
            finish(code == WebSocket.NORMAL_CLOSURE || reason == null || reason.isBlank() ? "The server closed the connection." : "Disconnected: " + reason + ".");
            return null;
        }

        @Override
        public void onError(WebSocket ws, Throwable error) {
            finish("The connection was lost.");
        }
    }
}
