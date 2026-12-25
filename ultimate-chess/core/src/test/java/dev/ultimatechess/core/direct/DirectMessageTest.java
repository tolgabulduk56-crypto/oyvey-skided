package dev.ultimatechess.core.direct;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class DirectMessageTest {
    private static final String ID = "k3f9";

    @Test
    void everyMessageSurvivesTheChat() {
        DirectMessage.Place place = new DirectMessage.Place("wood", 1234567.25, 64, -29999999.5, -179, 1.8f);
        List<DirectMessage> all = List.of(new DirectMessage.Invite(ID, "A_Sixteen_Letter", 5400, 60, 1, place), new DirectMessage.Invite(ID, "Bob", 0, 0, 0, null),
                new DirectMessage.Accept(ID), new DirectMessage.Decline(ID), new DirectMessage.Move(ID, 7, "e7e8q", 591_200, null), new DirectMessage.Move(ID, 0, "e2e4", -1, null),
                new DirectMessage.Flag(ID), new DirectMessage.Resign(ID), new DirectMessage.Draw(ID), new DirectMessage.NoDraw(ID), new DirectMessage.Sync(ID, 12), new DirectMessage.Rematch(ID));
        for (DirectMessage m : all) {
            String line = m.encode();
            assertEquals(m, DirectMessage.parse("Bob whispers to you: " + line));
            assertTrue(("msg A_Sixteen_Letter " + line).length() <= 256, line);
        }
    }

    @Test
    void readableForPeopleWithoutTheMod() {
        assertEquals("[UChess] 4... Nxe4 {k3f9 7 f6e4 6000}", new DirectMessage.Move(ID, 7, "f6e4", 600_000, "Nxe4").encode());
        assertTrue(new DirectMessage.Invite(ID, "Bob", 600, 0, 1, null).encode().startsWith("[UChess] Chess? 10+0, you play Black."));
    }

    @Test
    void ignoresNonsense() {
        for (String s : List.of("hello", "[UChess]", "[UChess] {}", "[UChess] {k3f9}", "[UChess] {k3f9 hack}", "[UChess] {k3f9 1 e9e4}", "[UChess] {k3f9 invite Bob 600 b}",
                "[UChess] {k3f9 invite Bob 99999+999 b}", "[UChess] {k3f9 accept now}", "{k3f9 accept} [UChess]", "[UChess] {k3f9 invite Bob 600+0 b wood NaN 1 1 1 1}",
                "[UChess] {k3f9 invite Bob 600+0 b wood 1 1 1 1 900}", "[UChess] {k3f9 sync 99999}", "[UChess] {k3f9 invite Bob;op 600+0 b}")) {
            assertNull(DirectMessage.parse(s), s);
        }
    }

    @Test
    void rematchIds() {
        String id = "zzzz";
        for (int i = 0; i < 1000; i++) {
            String next = DirectMessage.next(id);
            assertEquals(4, next.length());
            assertNotEquals(id, next);
            id = next;
        }
    }
}
