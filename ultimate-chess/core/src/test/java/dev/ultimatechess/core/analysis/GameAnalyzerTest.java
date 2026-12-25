package dev.ultimatechess.core.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Pgn;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.coach.CoachLevel;
import dev.ultimatechess.core.coach.Explanation;
import dev.ultimatechess.core.coach.MoveExplainer;
import dev.ultimatechess.core.coach.Weakness;
import dev.ultimatechess.core.engine.EngineService;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GameAnalyzerTest {
    @TempDir
    static Path dir;
    private static EngineService engine;

    @BeforeAll
    static void start() {
        engine = new EngineService("analysis test", () -> new EngineService.Settings(null, dir, true, 2, 32));
    }

    @AfterAll
    static void stop() {
        engine.close();
    }

    private static GameReport analyze(ChessGame game) throws Exception {
        return engine.submit(e -> GameAnalyzer.analyze(game, e, GameAnalyzer.Quality.FAST, null, null)).future().get(90, TimeUnit.SECONDS);
    }

    private static MoveReview move(GameReport r, String numbering, String san) {
        return r.moves().stream().filter(m -> (MoveReview.numbering(m.ply(), 1, true) + m.san()).equals(numbering + san)).findFirst().orElseThrow();
    }

    @Test
    void operaGame() throws Exception {
        ChessGame game = Pgn.parse("""
                [White "Paul Morphy"]
                [Black "Duke Karl / Count Isouard"]
                [Result "1-0"]

                1. e4 e5 2. Nf3 d6 3. d4 Bg4 4. dxe5 Bxf3 5. Qxf3 dxe5 6. Bc4 Nf6 7. Qb3 Qe7 8. Nc3 c6 9. Bg5 b5
                10. Nxb5 cxb5 11. Bxb5+ Nbd7 12. O-O-O Rd8 13. Rxd7 Rxd7 14. Rd1 Qe6 15. Bxd7+ Nxd7 16. Qb8+ Nxb8 17. Rd8# 1-0
                """).game();
        GameReport r = analyze(game);
        StringBuilder log = new StringBuilder();
        for (MoveReview m : r.moves()) {
            Position before = game.positionAt(m.ply());
            log.append(MoveReview.numbering(m.ply(), 1, true)).append(m.san()).append("  ").append(m.type().label()).append("  ")
                    .append(m.best()).append(" -> ").append(m.played()).append("\n");
            for (CoachLevel level : CoachLevel.values()) {
                Explanation e = MoveExplainer.explain(before, m, level);
                assertNotNull(e.headline());
                if (level == CoachLevel.INTERMEDIATE) {
                    log.append("    ").append(e.headline()).append('\n');
                    e.sections().forEach(s -> log.append("      * ").append(s.title()).append(": ").append(s.text()).append('\n'));
                }
                if (m.type().isError()) {
                    assertEquals(6, e.sections().size());
                    assertNotNull(e.exercise());
                    assertTrue(Position.fromFen(e.exercise().fen()).isLegal(e.exercise().accepted().get(0)));
                }
            }
        }
        assertEquals(MoveClass.BRILLIANT, move(r, "16.", "Qb8+").type(), log.toString());
        assertEquals(MoveClass.BOOK, move(r, "2.", "Nf3").type());
        assertTrue(r.opening().startsWith("Philidor Defense"), r.opening());
        assertTrue(r.white().accuracy() > r.black().accuracy());
        assertTrue(r.white().accuracy() > 80 && r.white().accuracy() <= 100, "" + r.white().accuracy());
        assertEquals(game.size() + 1, r.evaluations().size());
        assertTrue(r.evaluations().get(game.size()).isWinningMate());
    }

    @Test
    void namesTheReasonBehindMistakes() throws Exception {
        // 3... Nf6?? allows Qxf7#.
        GameReport scholar = analyze(Pgn.parse("1. e4 e5 2. Bc4 Nc6 3. Qh5 Nf6 4. Qxf7# 1-0").game());
        MoveReview nf6 = move(scholar, "3...", "Nf6");
        assertEquals(MoveClass.BLUNDER, nf6.type());
        ChessGame g = Pgn.parse("1. e4 e5 2. Bc4 Nc6 3. Qh5 Nf6 4. Qxf7# 1-0").game();
        assertEquals(Weakness.ALLOWED_MATE, MoveExplainer.explain(g.positionAt(5), nf6, CoachLevel.BEGINNER).weakness());

        // A bishop moved to a square where a pawn simply takes it.
        ChessGame drop = Pgn.parse("1. e4 e5 2. Qh5 Nc6 3. Qg4 d5 4. Qg3 Nf6 5. d3 Bd6 6. Bh6 gxh6 0-1").game();
        MoveReview bh6 = move(analyze(drop), "6.", "Bh6");
        Explanation e = MoveExplainer.explain(drop.positionAt(10), bh6, CoachLevel.BEGINNER);
        assertTrue(bh6.type().isError(), bh6.type() + " " + bh6.best() + " " + bh6.played());
        assertEquals(Weakness.HANGING_PIECES, e.weakness(), e.toString());
    }
}
