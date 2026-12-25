package dev.ultimatechess.core.protocol;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.ultimatechess.core.util.Json;
import java.lang.reflect.Modifier;
import java.util.HashMap;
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
