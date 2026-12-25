package dev.ultimatechess.core.bots;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Pgn;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.San;
import dev.ultimatechess.core.engine.JavaEngine;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class BotTest {
    @Test
    void repertoiresMatchTheChampions() {
        for (Champion c : Champion.values()) {
            Repertoire r = Repertoire.of(c);
            assertTrue(r.size() > 100, c + " " + r.size());
            Map<String, Integer> first = new HashMap<>();
            Random random = new Random(1);
            for (int i = 0; i < 300; i++) {
                int m = r.pick(Position.start(), random);
                assertTrue(Position.start().isLegal(m));
                first.merge(San.format(Position.start(), m), 1, Integer::sum);
            }
            if (c == Champion.FISCHER || c == Champion.TAL || c == Champion.POLGAR || c == Champion.ANAND) {
                assertTrue(first.getOrDefault("e4", 0) > 150, c + " " + first);
            }
            assertEquals(c, Champion.byId(c.id()));
            assertTrue(c.botName().endsWith(" AI"));
        }
        assertEquals("Kasparov AI", Champion.KASPAROV.botName());
    }

    @Test
    void everyDifficultyPlaysLegalMovesAndFindsMate() {
        for (Difficulty d : new Difficulty[]{Difficulty.ROOKIE, Difficulty.CLUB, Difficulty.EXPERT}) {
            BotPlayer bot = new BotPlayer(Champion.TAL, d, new Random(3));
            ChessGame game = new ChessGame();
            for (int i = 0; i < 14; i++) {
                BotPlayer.Choice c = bot.choose(game, 3000, new JavaEngine());
                assertTrue(game.play(c.move()), d + " " + Move.uci(c.move()));
            }
        }
        BotPlayer strong = new BotPlayer(Champion.CAPABLANCA, Difficulty.MASTER, new Random(1));
        ChessGame mate = new ChessGame("6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1");
        assertTrue(mate.play(strong.choose(mate, -1, new JavaEngine()).move()) && mate.isOver());
    }

    @Test
    void styleSeparatesTheChampions() {
        // Quiet recapture or a bishop sacrifice on h7: only the measured style is compared here, not the strength.
        Position p = Pgn.parse("1. e4 e6 2. d4 d5 3. Nc3 Nf6 4. e5 Nfd7 5. Nf3 Be7 6. Bd3 O-O 7. h4 c5").game().position();
        StyleFeatures sacrifice = StyleFeatures.of(p, java.util.List.of(p.parseUci("d3h7"), p.parseUci("g8h7")));
        StyleFeatures quiet = StyleFeatures.of(p, java.util.List.of(p.parseUci("d4c5"), p.parseUci("d7c5")));
        assertNotNull(quiet);
        assertTrue(Champion.TAL.style().score(sacrifice) > Champion.TAL.style().score(quiet));
        assertTrue(Champion.KARPOV.style().score(sacrifice) < Champion.TAL.style().score(sacrifice));
    }
}
