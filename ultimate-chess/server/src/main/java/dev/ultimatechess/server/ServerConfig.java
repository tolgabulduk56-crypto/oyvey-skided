package dev.ultimatechess.server;

import java.nio.file.Path;
import java.util.Map;

/**
 * Settings of a chess server.
 *
 * @param requireAccounts reject guests entirely
 * @param trustProxy      take the client address from X-Forwarded-For (only behind your own reverse proxy)
 * @param healthPort      port of the plain HTTP status page, 0 to disable it
 * @param publicHost      name under which players reach the server; other names are refused, empty accepts all
 */
public record ServerConfig(String name, String host, int port, Path data, boolean requireAccounts, boolean trustProxy,
                           int maxConnections, int maxPerAddress, int healthPort, String publicHost) {
    public static final int DEFAULT_PORT = 27960;

    /** Reads the settings of the standalone server from UCM_* environment variables. */
    public static ServerConfig fromEnvironment(Map<String, String> env) {
        return new ServerConfig(env.getOrDefault("UCM_NAME", "Ultimate Chess"), env.getOrDefault("UCM_HOST", "0.0.0.0"),
                number(env, "UCM_PORT", DEFAULT_PORT), Path.of(env.getOrDefault("UCM_DATA", "server-data")),
                Boolean.parseBoolean(env.getOrDefault("UCM_REQUIRE_ACCOUNTS", "false")),
                Boolean.parseBoolean(env.getOrDefault("UCM_TRUST_PROXY", "false")), number(env, "UCM_MAX_CONNECTIONS", 2000),
                number(env, "UCM_MAX_PER_ADDRESS", 8), number(env, "UCM_HEALTH_PORT", 0),
                env.getOrDefault("UCM_PUBLIC_HOST", "").trim());
    }

    private static int number(Map<String, String> env, String key, int fallback) {
        String v = env.get(key);
        if (v == null || v.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " must be a number, not \"" + v + "\"");
        }
    }

    /** Settings for a server hosted from inside the game. */
    public static ServerConfig embedded(String name, int port, Path data) {
        return new ServerConfig(name, "0.0.0.0", port, data, false, false, 64, 16, 0, "");
    }
}
