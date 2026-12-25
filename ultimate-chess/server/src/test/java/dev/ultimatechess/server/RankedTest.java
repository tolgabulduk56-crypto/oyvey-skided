package dev.ultimatechess.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.RatingCategory;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.protocol.ServerMessage;
import dev.ultimatechess.core.rating.Glicko2;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RankedTest {
    @TempDir
    Path dir;

    private static Matchmaker.Seek seek(int rating, boolean ranked, long since) {
        return new Matchmaker.Seek(new Session(null, "h" + rating + since, "localhost", 0), TimeControl.of(5, 0), ranked, rating, 50, since);
    }

    @Test
    void windowWidensWithWaitingTime() {
        Matchmaker m = new Matchmaker();
        m.add(seek(1200, true, 0));
        m.add(seek(1500, true, 0));
        assertTrue(m.match(1000, (a, b) -> true).isEmpty());
        assertEquals(1, m.match(20_000, (a, b) -> true).size());
        assertTrue(m.waiting().isEmpty());
    }

    @Test
    void picksTheClosestRatingAndRespectsTheQueues() {
        Matchmaker m = new Matchmaker();
        m.add(seek(1200, true, 0));
        m.add(seek(1270, true, 1));
        m.add(seek(1210, true, 2));
        m.add(seek(1205, false, 3));
        List<Matchmaker.Pair> pairs = m.match(100, (a, b) -> true);
        assertEquals(1, pairs.size());
        assertEquals(1210, pairs.get(0).b().rating());
        assertEquals(2, m.waiting().size());
        m.add(seek(1280, true, 4));
        assertTrue(m.match(200, (a, b) -> false).isEmpty(), "abuse rules can forbid a pairing");
        m.add(seek(400, false, 5));
        assertEquals(1, m.match(200, (a, b) -> false).size(), "friendly games ignore ratings");
    }

    @Test
    void playersAndGamesSurviveRestartsAndCrashes() throws Exception {
        try (FileStorage s = new FileStorage(dir)) {
            PlayerData p = new PlayerData("id-1", "Steve", 5);
            p.ladder(RatingCategory.BLITZ).apply(new Glicko2.Rating(1300, 200, 0.06), 1, 1000);
            s.savePlayer(p);
            p.name = "Alex";
            s.savePlayer(p);
            for (int i = 0; i < 3; i++) {
                s.saveGame(new Storage.StoredGame(new ServerMessage.GameInfo("g" + i, "Alex", "Bob", 1200, 1200, 300, 0, true, "e2e4 e7e5",
                        new long[]{1, 2}, -1, GameResult.DRAW, EndReason.AGREEMENT, null, 0), 100 + i, "id-1", null));
            }
        }
        Files.writeString(dir.resolve("players.jsonl"), "{\"id\":\"cut", StandardOpenOption.APPEND);
        Files.writeString(dir.resolve("games.jsonl"), "{\"game\":{\"id\":\"cut", StandardOpenOption.APPEND);
        try (FileStorage s = new FileStorage(dir)) {
            assertEquals(1, s.players().size());
            PlayerData p = s.playerByName("ALEX");
            assertEquals(1300, p.ladder(RatingCategory.BLITZ).info(1000).rating());
            assertEquals(1, p.ladder(RatingCategory.BLITZ).info(1000).wins());
            assertFalse(s.playerByName("steve") != null);
            assertEquals(3, s.gameCount("id-1"));
            assertEquals("g2", s.history("id-1", 0, 10).get(0).id());
            assertEquals("e2e4 e7e5", s.game("g1").game().moves());
            s.saveGame(new Storage.StoredGame(s.game("g1").game(), 500, null, null));
        }
        try (FileStorage s = new FileStorage(dir)) {
            assertEquals(3, s.gameCount("id-1"));
        }
    }
}
