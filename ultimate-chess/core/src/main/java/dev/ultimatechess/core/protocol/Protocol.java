package dev.ultimatechess.core.protocol;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.ultimatechess.core.util.Json;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;

/**
 * Text encoding of {@link ClientMessage} and {@link ServerMessage}: one JSON object per WebSocket
 * frame, with the record name in the field "t". The full description is in docs/PROTOCOL.md.
 */
public final class Protocol {
    public static final int VERSION = 1;
    /** Longest frame a server accepts from a client. */
    public static final int MAX_CLIENT_FRAME = 8 * 1024;
    /** Longest frame a client accepts from a server. */
    public static final int MAX_SERVER_FRAME = 512 * 1024;

    private static final Map<String, Class<?>> CLIENT = register(ClientMessage.class);
    private static final Map<String, Class<?>> SERVER = register(ServerMessage.class);

    private Protocol() {
    }

    private static Map<String, Class<?>> register(Class<?> parent) {
        Map<String, Class<?>> map = new HashMap<>();
        for (Class<?> c : parent.getDeclaredClasses()) {
            if (c.isRecord() && Modifier.isStatic(c.getModifiers()) && parent.isAssignableFrom(c)) {
                map.put(c.getSimpleName(), c);
            }
        }
        return map;
    }

    public static String encode(Object message) {
        JsonObject o = Json.GSON.toJsonTree(message).getAsJsonObject();
        o.addProperty("t", message.getClass().getSimpleName());
        return Json.GSON.toJson(o);
    }

    /** @throws JsonParseException for anything that is not a known, well-formed message */
    public static ClientMessage decodeClient(String text) {
        return (ClientMessage) decode(text, CLIENT);
    }

    /** @throws JsonParseException for anything that is not a known, well-formed message */
    public static ServerMessage decodeServer(String text) {
        return (ServerMessage) decode(text, SERVER);
    }

    /** Host part of an address or of a "Host" header: lower case, without the port. */
    public static String host(String authority) {
        String h = authority == null ? "" : authority.trim().toLowerCase(Locale.ROOT);
        int end = h.startsWith("[") ? h.indexOf(']') + 1 : h.indexOf(':');
        return end > 0 ? h.substring(0, end) : h;
    }

    /**
     * The id both sides use at Mojang's session service instead of the plain challenge. It depends on
     * the name of the chess server the player really talks to. So a malicious chess server can neither
     * sign the player in to a Minecraft server nor pass the proof on to another chess server.
     */
    public static String loginHash(String challenge, String host) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-1").digest(("ultimate-chess-login|" + host + "|" + challenge).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object decode(String text, Map<String, Class<?>> types) {
        try {
            JsonElement e = JsonParser.parseString(text);
            if (!e.isJsonObject() || !e.getAsJsonObject().has("t")) {
                throw new JsonParseException("Not a message");
            }
            String type = e.getAsJsonObject().get("t").getAsString();
            Class<?> c = types.get(type);
            if (c == null) {
                throw new JsonParseException("Unknown message " + type);
            }
            return Json.GSON.fromJson(e, c);
        } catch (JsonParseException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new JsonParseException(e);
        }
    }
}
