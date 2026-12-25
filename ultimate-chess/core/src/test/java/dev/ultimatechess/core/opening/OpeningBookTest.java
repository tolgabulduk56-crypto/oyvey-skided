package dev.ultimatechess.core.opening;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Pgn;
import java.util.List;
import org.junit.jupiter.api.Test;

class OpeningBookTest {
    @Test
    void namesOpeningsAndListsContinuations() {
        OpeningBook book = OpeningBook.get();
        assertTrue(book.all().size() > 3000);
        ChessGame najdorf = Pgn.parse("1. e4 c5 2. Nf3 d6 3. d4 cxd4 4. Nxd4 Nf6 5. Nc3 a6").game();
        OpeningBook.Opening o = book.classify(najdorf);
        assertEquals("B90", o.eco());
        assertTrue(o.name().contains("Najdorf"));
        assertTrue(book.isBook(najdorf.position()));
        List<OpeningBook.Continuation> first = book.continuations(new ChessGame().position());
        assertEquals("e4", first.get(0).san());
        assertTrue(first.get(0).masters().total() > 1000);
        assertFalse(book.search("sicilian najdorf", 10).isEmpty());
        assertTrue(book.search("zzzz", 10).isEmpty());
    }

    @Test
    void recognisesTranspositions() {
        ChessGame a = Pgn.parse("1. d4 Nf6 2. c4 g6 3. Nc3 Bg7 4. e4 d6").game();
        ChessGame b = Pgn.parse("1. c4 g6 2. Nc3 Bg7 3. d4 d6 4. e4 Nf6").game();
        assertEquals(OpeningBook.get().classify(a).name(), OpeningBook.get().classify(b).name());
    }
}
