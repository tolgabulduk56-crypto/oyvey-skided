package dev.ultimatechess.core.chess;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

class RulesTest {
    private static ChessGame play(ChessGame game, String... sans) {
        for (String san : sans) {
            int move = San.parse(game.position(), san);
            assertTrue(move != Move.NONE && game.play(move), "illegal move " + san + " in " + game.position());
        }
        return game;
    }

    @Test
    void foolsMateIsCheckmate() {
        ChessGame g = play(new ChessGame(), "f3", "e5", "g4", "Qh4#");
        assertEquals(GameResult.BLACK_WINS, g.result());
        assertEquals(EndReason.CHECKMATE, g.reason());
        assertEquals("Qh4#", g.plies().get(3).san());
        assertEquals("Black wins by checkmate", g.outcomeText());
    }

    @Test
    void enPassantCastlingAndPromotion() {
        ChessGame g = play(new ChessGame(), "e4", "a6", "e5", "d5", "exd6", "Nf6", "Nf3", "g6", "Be2", "Bg7", "O-O", "O-O");
        assertEquals("exd6", g.plies().get(4).san());
        assertEquals(Position.KING, g.position().at(Squares.parse("g1")));
        ChessGame p = play(new ChessGame("8/P6k/8/8/8/8/7K/8 w - - 0 1"), "a8=N");
        assertEquals(Position.KNIGHT, p.position().at(Squares.parse("a8")));
    }

    @Test
    void stalemateThreefoldFiftyMovesAndInsufficientMaterial() {
        ChessGame stale = play(new ChessGame("7k/5Q2/8/8/8/8/8/K7 w - - 0 1"), "Qg6");
        assertEquals(EndReason.STALEMATE, stale.reason());
        assertEquals(EndReason.STALEMATE, new ChessGame("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1").reason());
        ChessGame rep = play(new ChessGame(), "Nf3", "Nf6", "Ng1", "Ng8", "Nf3", "Nf6", "Ng1", "Ng8");
        assertEquals(EndReason.THREEFOLD, rep.reason());
        ChessGame fifty = play(new ChessGame("7k/8/8/8/8/8/R7/K7 w - - 99 80"), "Ra3");
        assertEquals(EndReason.FIFTY_MOVES, fifty.reason());
        assertEquals(EndReason.INSUFFICIENT_MATERIAL, new ChessGame("7k/8/8/8/8/8/B7/K7 w - - 0 1").reason());
        assertEquals(EndReason.INSUFFICIENT_MATERIAL, new ChessGame("b6k/8/8/8/8/8/8/K6B w - - 0 1").reason());
        assertFalse(new ChessGame("1b5k/8/8/8/8/8/8/K6B w - - 0 1").isOver());
    }

    @Test
    void flaggingAgainstLoneKingIsADraw() {
        ChessGame g = new ChessGame("7k/8/8/8/8/8/R7/K7 w - - 0 1");
        g.flag(Position.WHITE);
        assertEquals(GameResult.DRAW, g.result());
        ChessGame h = new ChessGame("7k/8/8/8/8/8/R7/K7 w - - 0 1");
        h.flag(Position.BLACK);
        assertEquals(GameResult.WHITE_WINS, h.result());
    }

    @Test
    void sanDisambiguation() {
        Position p = Position.fromFen("6k1/8/8/8/R6R/8/8/R5K1 w - - 0 1");
        assertEquals("Rad4", San.format(p, p.parseUci("a4d4")));
        assertEquals("R1a3", San.format(p, p.parseUci("a1a3")));
        Position q = Position.fromFen("6k1/8/8/8/Q6Q/8/8/K6Q w - - 0 1");
        assertEquals("Qh4e4", San.format(q, q.parseUci("h4e4")).replace("+", ""));
        assertEquals(q.parseUci("h4e4"), San.parse(q, "Qh4e4"));
        assertEquals(Move.NONE, San.parse(q, "Qe4"));
    }

    @Test
    void takeBackReopensTheGame() {
        ChessGame g = play(new ChessGame(), "f3", "e5", "g4", "Qh4#");
        g.takeBack(1);
        assertFalse(g.isOver());
        assertEquals(3, g.size());
        assertEquals(Position.BLACK, g.sideToMove());
    }

    @Test
    void pgnRoundTripKeepsMovesClocksAndResult() {
        String pgn = """
                [Event "Live Chess"]
                [Site "Chess.com"]
                [White "Alice"]
                [Black "Bob \\"The Rook\\""]
                [Result "1-0"]
                [Termination "Alice won by resignation"]

                1. e4 {[%clk 0:02:59.9]} 1... e5 {[%clk 0:02:58]} 2. Nf3 $1 (2. f4 exf4 (2... d5)) 2... Nc6
                3. Bb5 ; the Ruy Lopez
                a6 1-0
                """;
        Pgn.Parsed parsed = Pgn.parse(pgn);
        assertEquals(6, parsed.game().size());
        assertEquals(179_900, parsed.game().plies().get(0).clockMillis());
        assertEquals("Bob \"The Rook\"", parsed.tag("Black"));
        assertEquals(EndReason.RESIGNATION, parsed.game().reason());
        Pgn.Parsed again = Pgn.parse(Pgn.write(parsed.tags(), parsed.game()));
        assertEquals(parsed.game().moves(), again.game().moves());
        assertEquals(179_900, again.game().plies().get(0).clockMillis());
        assertEquals(GameResult.WHITE_WINS, again.game().result());
    }

    @Test
    void pgnImportSkipsBrokenGames() {
        Pgn.Import all = Pgn.parseAll("""
                [Event "A"]

                1. e4 e5 *

                [Event "B"]

                1. e4 Ke4 *

                [Event "C"]
                [FEN "4k3/8/8/8/8/8/4P3/4K3 b - - 0 1"]

                1... Kd7 2. e4 1/2-1/2
                """);
        assertEquals(2, all.games().size());
        assertEquals(1, all.errors().size());
        assertTrue(all.errors().get(0).contains("Ke4"));
        assertTrue(Pgn.write(Map.of(), all.games().get(1).game()).contains("1... Kd7"));
    }

    @Test
    void invalidFensAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> Position.fromFen("8/8/8/8/8/8/8/8 w - - 0 1"));
        assertThrows(IllegalArgumentException.class, () -> Position.fromFen("rnbqkbnr/ppppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w - - 0 1"));
        assertThrows(IllegalArgumentException.class, () -> Position.fromFen("4k3/4R3/8/8/8/8/8/4K3 w - - 0 1"));
        assertFalse(Position.isValidFen("hello"));
    }

    @Test
    void clockCountsDownAndAddsIncrement() {
        ChessClock clock = new ChessClock(new TimeControl(60, 2));
        clock.start(Position.WHITE, 1000);
        assertEquals(55_000, clock.remaining(Position.WHITE, 6000));
        clock.press(6000);
        assertEquals(57_000, clock.remaining(Position.WHITE, 9000));
        assertEquals(57_000, clock.remaining(Position.BLACK, 9000));
        assertTrue(clock.flagged(67_000));
        assertEquals("0:09.7", ChessClock.format(9_750));
        assertEquals("1:00:05", ChessClock.format(3_605_000));
    }

    @Test
    void timeControlCategories() {
        assertEquals(RatingCategory.BULLET, TimeControl.of(2, 1).category());
        assertEquals(RatingCategory.BLITZ, TimeControl.of(3, 0).category());
        assertEquals(RatingCategory.BLITZ, TimeControl.of(5, 3).category());
        assertEquals(RatingCategory.RAPID, TimeControl.of(10, 0).category());
        assertEquals(RatingCategory.RAPID, TimeControl.of(15, 10).category());
        assertEquals(RatingCategory.CLASSICAL, TimeControl.of(30, 0).category());
        assertEquals(new TimeControl(180, 2), TimeControl.fromPgn("180+2"));
        assertEquals(TimeControl.UNLIMITED, TimeControl.fromPgn("1/86400"));
    }
}
