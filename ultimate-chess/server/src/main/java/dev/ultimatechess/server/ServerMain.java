package dev.ultimatechess.server;

import java.io.IOException;

/** Entry point of the standalone server. Configuration comes from UCM_* environment variables. */
public final class ServerMain {
    private ServerMain() {
    }

    public static void main(String[] args) throws IOException {
        ServerConfig config;
        try {
            config = ServerConfig.fromEnvironment(System.getenv());
        } catch (IllegalArgumentException e) {
            System.err.println("Invalid configuration: " + e.getMessage());
            System.exit(2);
            return;
        }
        ChessServer server = new ChessServer(config, new FileStorage(config.data()), AccountVerifier.mojang());
        try {
            server.start();
        } catch (IOException e) {
            System.err.println(e.getMessage());
            System.exit(1);
            return;
        }
        Object forever = new Object();
        Runtime.getRuntime().addShutdownHook(new Thread(server::close, "shutdown"));
        synchronized (forever) {
            try {
                while (true) {
                    forever.wait();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
