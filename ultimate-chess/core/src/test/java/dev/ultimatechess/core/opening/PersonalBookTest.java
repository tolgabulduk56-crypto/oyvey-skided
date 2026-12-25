package dev.ultimatechess.core.opening;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.library.GameRecord;
import java.util.List;
import org.junit.jupiter.api.Test;

class PersonalBookTest {
    private static GameRecord game(int side, String moves, GameResult result) {
        return new GameRecord(moves + side + result, 0, GameRecord.Source.LOCAL, "A", "B", 0, 0, side, TimeControl.UNLIMITED.pgn(), null, moves, null,
                result, EndReason.IMPORTED, "", "", null, 0, null);
    }

    @Test
    void countsResultsFromThePlayersPointOfView() {
        PersonalBook b = PersonalBook.of(List.of(game(Position.WHITE, "e2e4 e7e5", GameResult.WHITE_WINS), game(Position.WHITE, "e2e4 c7c5", GameResult.BLACK_WINS),
                game(Position.BLACK, "e2e4 e7e5", GameResult.BLACK_WINS), game(-1, "d2d4 d7d5", GameResult.DRAW)));
        assertEquals(3, b.games());
        Position start = new dev.ultimatechess.core.chess.ChessGame().position();
        List<PersonalBook.Entry> first = b.moves(start);
        assertEquals(1, first.size());
        assertEquals(new PersonalBook.Entry(start.parseUci("e2e4"), true, 2, 0, 1), first.get(0));
        start.make(start.parseUci("e2e4"));
        List<PersonalBook.Entry> second = b.moves(start);
        assertEquals("e7e5", Move.uci(second.get(0).move()));
        assertEquals(2, second.get(0).wins());
        assertTrue(second.get(0).own());
        assertEquals(1, second.get(1).losses());
    }
}
