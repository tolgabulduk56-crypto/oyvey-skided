package dev.ultimatechess.server;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/** Confirms that a client owns the Minecraft account it claims to be. */
public interface AccountVerifier {
    /** A confirmed account. {@code id} is the UUID without dashes. */
    record Account(String id, String name) {
    }

    /** Completes with null when the account could not be confirmed. */
    CompletableFuture<Account> verify(String name, String serverId);

    /**
     * The handshake Minecraft servers use themselves: the client registers a random id at Mojang, the
     * server asks Mojang about it. No password or token ever reaches the chess server.
     */
    static AccountVerifier mojang() {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
        return (name, serverId) -> {
            URI uri = URI.create("https://sessionserver.mojang.com/session/minecraft/hasJoined?username="
                    + URLEncoder.encode(name, StandardCharsets.UTF_8) + "&serverId=" + URLEncoder.encode(serverId, StandardCharsets.UTF_8));
            return http.sendAsync(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).build(), HttpResponse.BodyHandlers.ofString())
                    .thenApply(r -> {
                        if (r.statusCode() != 200) {
                            return null;
                        }
                        JsonObject o = JsonParser.parseString(r.body()).getAsJsonObject();
                        return new Account(o.get("id").getAsString(), o.get("name").getAsString());
                    }).exceptionally(e -> null);
        };
    }
}
