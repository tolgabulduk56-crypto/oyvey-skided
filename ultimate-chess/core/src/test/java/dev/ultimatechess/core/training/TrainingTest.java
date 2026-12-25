package dev.ultimatechess.core.training;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.engine.EngineService;
import dev.ultimatechess.core.engine.Score;
import dev.ultimatechess.core.engine.SearchRequest;
import dev.ultimatechess.core.engine.SearchResult;
import dev.ultimatechess.core.opening.OpeningBook;
import java.nio.file.Path;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TrainingTest {
    @TempDir
    static Path dir;

    /** The engine confirms that each drill has the promised result, and that winning ones can be converted. */
    @Test
    void drillsHoldWhatTheyPromise() throws Exception {
        try (EngineService s = new EngineService("drill test", () -> new EngineService.Settings(null, dir, true, 2, 64))) {
            for (Drill d : Drill.ALL) {
                boolean technical = d.goal() == Drill.Goal.MATE;
                SearchResult r = s.search(SearchRequest.of(d.fen(), 26, 2500, 1), null).future().get(20, TimeUnit.SECONDS);
                if (d.goal() == Drill.Goal.DRAW) {
                    assertTrue(Math.abs(r.score().value()) < 150, d.id() + " " + r.score());
                } else {
                    assertTrue(r.score().value() > (technical ? 300 : 250), d.id() + " " + r.score());
                }
            }
        }
    }

    @Test
    void engineSolvesDrillsWithinTheMoveLimit() throws Exception {
        try (EngineService s = new EngineService("drill test", () -> new EngineService.Settings(null, dir, true, 2, 64))) {
            for (String id : new String[]{"mate-queen", "mate-two-rooks", "mate-rook", "pawn-square", "pawn-key-squares", "pawn-breakthrough",
                    "rook-lucena", "queen-vs-pawn", "rook-philidor", "wrong-bishop", "pawn-opposition-draw", "rook-vs-pawn", "pawn-opposition-win"}) {
                Drill d = Drill.ALL.stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
                DrillSession session = new DrillSession(d);
                ChessGame g = session.game();
                StringBuilder log = new StringBuilder();
                while (session.status() == DrillSession.Status.RUNNING) {
                    boolean player = g.sideToMove() == d.side();
                    SearchResult r = s.search(SearchRequest.of(g, player ? 24 : 16, 3000, 1), null).future().get(20, TimeUnit.SECONDS);
                    if (!player && session.wouldFail(r.score().negate())) {
                        r = s.search(SearchRequest.of(g, 30, 3000, 1), null).future().get(20, TimeUnit.SECONDS);
                    }
                    Score own = g.sideToMove() == d.side() ? r.score() : r.score().negate();
                    log.append(Move.uci(r.bestMove())).append(" ").append(r.score()).append(" d").append(r.depth()).append("; ");
                    g.play(r.bestMove());
                    session.judge(g.sideToMove() == d.side() ? own : null);
                }
                assertEquals(DrillSession.Status.SUCCESS, session.status(), id + ": " + session.message() + " after " + session.movesPlayed() + " with " + s.engineName() + ", " + log);
            }
        }
    }

    @Test
    void openingTrainerFollowsTheLineAndBeyond() {
        OpeningBook.Opening spanish = OpeningBook.get().search("ruy lopez: closed", 1).get(0);
        OpeningTrainer t = new OpeningTrainer(spanish, Position.WHITE, new Random(2));
        while (!t.isFinished()) {
            if (t.isPlayersTurn()) {
                assertEquals(OpeningTrainer.Verdict.CORRECT, t.play(t.expected()));
            } else {
                assertTrue(t.reply() != 0);
            }
        }
        assertTrue(t.game().size() >= spanish.line().size());
        OpeningTrainer wrong = new OpeningTrainer(spanish, Position.WHITE, new Random(2));
        assertEquals(OpeningTrainer.Verdict.WRONG, wrong.play(Position.start().parseUci("h2h4")));
        assertEquals(OpeningTrainer.Verdict.PLAYABLE, wrong.play(Position.start().parseUci("d2d4")));
        assertEquals(1, wrong.mistakes());
    }
}
