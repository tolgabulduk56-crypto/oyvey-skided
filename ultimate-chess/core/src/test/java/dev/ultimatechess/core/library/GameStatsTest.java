package dev.ultimatechess.core.library;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.TimeControl;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class GameStatsTest {
    private final List<GameRecord> games = new ArrayList<>();

    private void game(int side, GameResult result, EndReason reason, String opponent, GameRecord.Source source) {
        ChessGame g = new ChessGame();
        g.play(g.position().parseUci("e2e4"));
        g.play(g.position().parseUci("e7e5"));
        g.finish(result, reason);
        games.add(GameRecord.of(g, source, side == 0 ? "Me" : opponent, side == 1 ? "Me" : opponent, 0, 0, side, TimeControl.of(3, 0), 1000 + games.size()));
    }

    @Test
    void countsFromThePlayersPointOfView() {
        game(0, GameResult.WHITE_WINS, EndReason.CHECKMATE, "Ann", GameRecord.Source.AI);
        game(1, GameResult.BLACK_WINS, EndReason.RESIGNATION, "Ann", GameRecord.Source.AI);
        game(1, GameResult.WHITE_WINS, EndReason.TIMEOUT, "Ben", GameRecord.Source.ONLINE_RANKED);
        game(0, GameResult.DRAW, EndReason.STALEMATE, "Ann", GameRecord.Source.AI);
        game(0, GameResult.WHITE_WINS, EndReason.CHECKMATE, "Ben", GameRecord.Source.AI);
        game(-1, GameResult.WHITE_WINS, EndReason.CHECKMATE, "Cid", GameRecord.Source.LOCAL);
        GameStats s = GameStats.of(games);
        assertEquals(new GameStats.Group("All games", 3, 1, 1), s.total());
        assertEquals(0.7, s.total().score(), 1e-9);
        assertEquals(1, s.streak());
        assertEquals(2, s.bestStreak());
        assertEquals(List.of(new GameStats.Group("With White", 2, 1, 0), new GameStats.Group("With Black", 1, 0, 1)), s.colors());
        assertEquals(new GameStats.Group("Ann", 2, 1, 0), s.opponents().get(0));
        assertEquals("Against AI", s.sources().get(0).name());
        assertEquals(2, s.won().get(EndReason.CHECKMATE));
        assertEquals(1, s.lost().get(EndReason.TIMEOUT));
        assertEquals(1, s.moves(), 1e-9);
        assertEquals(0, GameStats.of(List.of()).total().games());
    }
}
