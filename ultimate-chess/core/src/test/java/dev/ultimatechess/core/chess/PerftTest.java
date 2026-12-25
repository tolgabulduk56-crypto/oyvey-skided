package dev.ultimatechess.core.chess;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Move generator correctness against the well known perft numbers. */
class PerftTest {
    @ParameterizedTest
    @CsvSource({
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1, 5, 4865609",
            "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1, 4, 4085603",
            "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1, 6, 11030083",
            "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1, 4, 422333",
            "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8, 4, 2103487",
            "r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - - 0 10, 4, 3894594",
            "8/8/1k6/2b5/2pP4/8/5K2/8 b - d3 0 1, 6, 1440467",
            "5k2/8/8/8/8/8/8/4K2R w K - 0 1, 6, 661072",
            "r3k2r/8/3Q4/8/8/5q2/8/R3K2R b KQkq - 0 1, 4, 1720476",
            "2K2r2/4P3/8/8/8/8/8/3k4 w - - 0 1, 6, 3821001"
    })
    void perft(String fen, int depth, long expected) {
        Position pos = Position.fromFen(fen);
        long key = pos.key();
        assertEquals(expected, count(pos, depth));
        assertEquals(key, pos.key(), "unmake must restore the hash key");
        assertEquals(Position.fromFen(fen).toFen(), pos.toFen());
    }

    private static long count(Position pos, int depth) {
        int[] moves = new int[Position.MAX_MOVES];
        int n = pos.generate(moves, false);
        if (depth == 1) {
            return n;
        }
        long total = 0;
        for (int i = 0; i < n; i++) {
            pos.make(moves[i]);
            total += count(pos, depth - 1);
            pos.unmake();
        }
        return total;
    }
}
