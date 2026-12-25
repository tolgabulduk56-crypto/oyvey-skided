package dev.ultimatechess.server;

import dev.ultimatechess.core.protocol.Protocol;
import dev.ultimatechess.core.protocol.ServerMessage;
import org.java_websocket.WebSocket;

/** One connected client. Only touched by the server's logic thread, except for {@link #allow}. */
final class Session {
    private static final int BURST = 40;
    private static final double PER_SECOND = 12;

    final WebSocket socket;
    /** Salted hash of the address; used to spot several players of one household, never stored. */
    final String household;
    final long connectedAt;
    /** Name of this server as the client sees it. */
    final String host;

    /** Display name; guests get a leading "~" so they can never impersonate an account. */
    String name;
    /** Null for guests. */
    PlayerData account;
    boolean ready;
    String claimedName;
    String serverId;
    String room;

    private double tokens = BURST;
    private long refilled;

    Session(WebSocket socket, String household, String host, long now) {
        this.socket = socket;
        this.household = household;
        this.host = host;
        this.connectedAt = now;
        this.refilled = now;
    }

    boolean isGuest() {
        return account == null;
    }

    /** Token bucket; called on the network thread before a message is even parsed. */
    synchronized boolean allow(long now) {
        tokens = Math.min(BURST, tokens + (now - refilled) / 1000.0 * PER_SECOND);
        refilled = now;
        if (tokens < 1) {
            return false;
        }
        tokens--;
        return true;
    }

    void send(ServerMessage message) {
        if (socket.isOpen()) {
            socket.send(Protocol.encode(message));
        }
    }

    void problem(String code, String text) {
        send(new ServerMessage.Problem(code, text, false));
    }

    void reject(String code, String text) {
        send(new ServerMessage.Problem(code, text, true));
        socket.close(1008, code);
    }
}
