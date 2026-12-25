package dev.ultimatechess.core.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.San;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EngineTest {
    @TempDir
    static Path dir;

    private static EngineService service(boolean allowNative) {
        return new EngineService("test engine", () -> new EngineService.Settings(null, dir, allowNative, 1, 16));
    }

    private static void solves(ChessEngine engine, String fen, String san, int depth) {
        Position p = Position.fromFen(fen);
        SearchResult r = engine.search(SearchRequest.of(fen, depth, 8000, 1), null);
        assertEquals(san, San.format(p, r.bestMove()), engine.name() + " in " + fen + " -> " + r.score());
    }

    @Test
    void javaEngineFindsTactics() {
        JavaEngine e = new JavaEngine();
        solves(e, "6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1", "Rd8#", 3);
        solves(e, "r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4", "Qxf7#", 3);
        solves(e, "2rr3k/pp3pp1/1nnqbN1p/3pN3/2pP4/2P3Q1/PPB4P/R4RK1 w - - 0 1", "Qg6", 14);
        solves(e, "r1bq2rk/pp3pbp/2p1p1pQ/7P/3P4/2PB1N2/PP3PPR/2KR4 w - - 0 1", "Qxh7+", 12);
        solves(e, "5k2/6pp/p1qN4/1p1p4/3P4/2PKP2Q/PP3r2/3R4 b - - 0 1", "Qc4+", 12);
    }

    @Test
    void javaEngineReportsMateAndMultiPv() {
        JavaEngine e = new JavaEngine();
        SearchResult mate = e.search(SearchRequest.of("7k/8/5K2/8/8/8/8/6Q1 w - - 0 1", 6, 5000, 1), null);
        assertTrue(mate.score().isWinningMate(), mate.score().toString());
        SearchResult multi = e.search(SearchRequest.of(Position.START_FEN, 6, 5000, 4), null);
        assertEquals(4, multi.lines().size());
        assertEquals(4, multi.lines().stream().map(SearchResult.Line::firstMove).distinct().count());
        SearchResult none = e.search(SearchRequest.of("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1", 4, 0, 1), null);
        assertEquals(Move.NONE, none.bestMove());
    }

    @Test
    void bundledStockfishSearchesAndStops() throws Exception {
        try (EngineService s = service(true)) {
            SearchResult r = s.search(SearchRequest.of("r1b1kb1r/pppp1ppp/5q2/4n3/3KP3/2N3PN/PPP4P/R1BQ1B1R b kq - 0 1", 14, 0, 3), null)
                    .future().get(30, TimeUnit.SECONDS);
            assertTrue(s.engineName().startsWith("Stockfish"), s.engineName() + " / " + s.lastProblem());
            assertEquals("f8c5", Move.uci(r.bestMove()));
            assertTrue(r.score().isWinningMate());
            assertEquals(3, r.lines().size());
            var job = s.search(SearchRequest.of(Position.START_FEN, 0, 60_000, 1), null);
            Thread.sleep(150);
            job.cancel();
            SearchResult next = s.search(SearchRequest.of(Position.START_FEN, 8, 0, 1), null).future().get(5, TimeUnit.SECONDS);
            assertNotNull(next);
        }
    }

    @Test
    void fallsBackToJavaWhenNativeEngineIsDisabledOrBroken() throws Exception {
        try (EngineService s = service(false)) {
            SearchResult r = s.search(SearchRequest.of(Position.START_FEN, 4, 0, 1), null).future().get(10, TimeUnit.SECONDS);
            assertTrue(r.bestMove() != Move.NONE);
            assertEquals("Built-in engine", s.engineName());
        }
    }

    @Test
    void closingWhileAJobFinishesIsQuiet() throws Exception {
        java.util.List<Throwable> problems = new java.util.concurrent.CopyOnWriteArrayList<>();
        Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> problems.add(e));
        try {
            for (int i = 0; i < 200; i++) {
                EngineService s = service(false);
                s.submit(e -> 1).future().get(5, TimeUnit.SECONDS);
                s.close();
                assertTrue(s.submit(e -> 1).future().isCompletedExceptionally());
                s.reset();
            }
            Thread.sleep(100);
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(old);
        }
        assertEquals(List.of(), problems);
    }

    @Test
    void staticExchange() {
        Position p = Position.fromFen("1k1r3q/1ppn3p/p4b2/4p3/8/P2N2P1/1PP1R1BP/2K1Q3 w - - 0 1");
        assertEquals(-220, See.evaluate(p, p.parseUci("d3e5")));
        Position q = Position.fromFen("1k1r4/1pp4p/p7/4p3/8/P5P1/1PP4P/2K1R3 w - - 0 1");
        assertEquals(100, See.evaluate(q, q.parseUci("e1e5")));
        Position hang = Position.fromFen("4k3/8/8/3n4/4P3/8/8/4K3 w - - 0 1");
        assertEquals(320, See.threatOn(hang, 35, Position.WHITE));
        assertTrue(See.isHanging(hang, 35));
    }

    @Test
    void evaluationIsSymmetric() {
        for (String fen : List.of("r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3",
                "8/5pk1/6p1/3P4/8/2R3P1/5PK1/2r5 w - - 0 1")) {
            Position p = Position.fromFen(fen);
            Position m = Position.fromFen(mirror(fen));
            assertEquals(Evaluator.evaluate(p), Evaluator.evaluate(m));
        }
    }

    private static String mirror(String fen) {
        String[] parts = fen.split(" ");
        String[] ranks = parts[0].split("/");
        StringBuilder sb = new StringBuilder();
        for (int i = 7; i >= 0; i--) {
            for (char c : ranks[i].toCharArray()) {
                sb.append(Character.isUpperCase(c) ? Character.toLowerCase(c) : Character.toUpperCase(c));
            }
            sb.append(i > 0 ? "/" : "");
        }
        return sb + (parts[1].equals("w") ? " b - - 0 1" : " w - - 0 1");
    }
}
