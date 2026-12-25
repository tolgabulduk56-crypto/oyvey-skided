package dev.ultimatechess.client.online;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.server.AccountVerifier;
import dev.ultimatechess.server.ChessServer;
import dev.ultimatechess.server.FileStorage;
import dev.ultimatechess.server.ServerConfig;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** The chess server that comes with the mod, run inside the game for friends or the local network. */
public final class LocalHost {
    private ChessServer server;
    private boolean starting;
    private String problem;

    public boolean isRunning() {
        return server != null;
    }

    public boolean isStarting() {
        return starting;
    }

    public String problem() {
        return problem;
    }

    public int connections() {
        return server == null ? 0 : server.connections();
    }

    public int port() {
        return server == null ? Chess.settings().hostPort : server.port();
    }

    /** Opens the port and connects the player's own client. */
    public void start() {
        if (starting || server != null) {
            return;
        }
        starting = true;
        problem = null;
        int port = Chess.settings().hostPort;
        String name = Chess.playerName() + "'s chess server";
        Path data = Chess.directory().resolve("hosted-server");
        CompletableFuture.supplyAsync(() -> {
            try {
                ChessServer s = new ChessServer(ServerConfig.embedded(name, port, data), new FileStorage(data), AccountVerifier.mojang());
                s.start();
                return s;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }).whenComplete((s, error) -> Chess.onClient(() -> {
            starting = false;
            if (error != null) {
                Throwable cause = error.getCause() instanceof UncheckedIOException u ? u.getCause() : error;
                problem = cause.getMessage();
                Chess.LOG.warn("Cannot host a chess server", cause);
                return;
            }
            server = s;
            Chess.settings().server = "localhost:" + s.port();
            Chess.saveSettings();
            Chess.online().connect();
        }));
    }

    public void stop() {
        ChessServer s = server;
        server = null;
        if (s != null) {
            if (Chess.settings().server.equals("localhost:" + s.port())) {
                Chess.online().disconnect();
            }
            Thread t = new Thread(s::close, "Chess server shutdown");
            t.start();
        }
    }

    /** Addresses of this computer that others in the same network can use. */
    public static List<String> addresses() {
        List<String> out = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || n.isVirtual()) {
                    continue;
                }
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) {
                        out.add(a.getHostAddress());
                    }
                }
            }
        } catch (SocketException e) {
            Chess.LOG.debug("Cannot list network addresses", e);
        }
        return out;
    }
}
