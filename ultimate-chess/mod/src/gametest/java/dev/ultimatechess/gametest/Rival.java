package dev.ultimatechess.gametest;

import dev.ultimatechess.core.protocol.ClientMessage;
import dev.ultimatechess.core.protocol.Protocol;
import dev.ultimatechess.core.protocol.ServerMessage;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/** Another player on the chess server, played by the test. */
final class Rival implements WebSocket.Listener, AutoCloseable {
    private static int address = 1;

    final String name;
    private final HttpClient http = HttpClient.newHttpClient();
    private final StringBuilder text = new StringBuilder();
    private final List<ServerMessage> inbox = new CopyOnWriteArrayList<>();
    private final WebSocket socket;

    Rival(int port, String name, boolean guest) {
        this.name = name;
        // The test server trusts this header, so every rival seems to live somewhere else.
        this.socket = http.newWebSocketBuilder().header("X-Forwarded-For", "10.0.0." + address++).buildAsync(URI.create("ws://localhost:" + port), this).join();
        send(new ClientMessage.Hello(Protocol.VERSION, "test", name, guest));
        if (!guest) {
            await(ServerMessage.Challenge.class, m -> true);
            send(new ClientMessage.Authenticate());
        }
        await(ServerMessage.Welcome.class, m -> true);
    }

    @Override
    public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
        text.append(data);
        if (last) {
            inbox.add(Protocol.decodeServer(text.toString()));
            text.setLength(0);
        }
        ws.request(1);
        return null;
    }

    void send(ClientMessage m) {
        socket.sendText(Protocol.encode(m), true).join();
    }

    /** Takes the next matching message out of the inbox, or returns null. */
    <T extends ServerMessage> T poll(Class<T> type, Predicate<T> filter) {
        for (ServerMessage m : inbox) {
            if (type.isInstance(m) && filter.test(type.cast(m))) {
                inbox.remove(m);
                return type.cast(m);
            }
        }
        return null;
    }

    /** Waits for something that does not depend on the Minecraft client. */
    <T extends ServerMessage> T await(Class<T> type, Predicate<T> filter) {
        long end = System.nanoTime() + 8_000_000_000L;
        while (System.nanoTime() < end) {
            T m = poll(type, filter);
            if (m != null) {
                return m;
            }
            try {
                TimeUnit.MILLISECONDS.sleep(10);
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        }
        throw new AssertionError(name + " did not receive " + type.getSimpleName());
    }

    @Override
    public void close() {
        socket.abort();
        http.shutdownNow();
    }
}
