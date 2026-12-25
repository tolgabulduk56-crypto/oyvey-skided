package dev.ultimatechess.core.protocol;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParseException;
import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.GameResult;
import org.junit.jupiter.api.Test;

class ProtocolTest {
    @Test
    void roundTrip() {
        ClientMessage.Move move = new ClientMessage.Move("abc", 3, "e2e4");
        assertEquals(move, Protocol.decodeClient(Protocol.encode(move)));
        ServerMessage.Ended ended = new ServerMessage.Ended("g", GameResult.DRAW, EndReason.STALEMATE, new long[]{1, 2}, null, null);
        ServerMessage.Ended back = (ServerMessage.Ended) Protocol.decodeServer(Protocol.encode(ended));
        assertEquals(GameResult.DRAW, back.result());
        assertArrayEquals(new long[]{1, 2}, back.clocks());
    }

    @Test
    void rejectsGarbage() {
        for (String s : new String[]{"", "[]", "{}", "{\"t\":\"Nope\"}", "{\"t\":5}", "{\"t\":\"Move\",\"ply\":\"x\"}", "not json", "{\"t\":\"Welcome\"}"}) {
            assertThrows(JsonParseException.class, () -> Protocol.decodeClient(s), s);
        }
    }

    @Test
    void roomKeysDoNotRevealTheWorld() {
        String key = WorldRoom.key(42, "minecraft:overworld");
        assertTrue(WorldRoom.isValid(key));
        assertEquals(key, WorldRoom.key(42, "minecraft:overworld"));
        assertTrue(!key.equals(WorldRoom.key(42, "minecraft:the_nether")));
    }
}
