package dev.ultimatechess.core.engine;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Position;
import java.util.List;

/**
 * What to search and for how long. At least one of depth, time or nodes must be limited.
 *
 * @param startFen   position the moves are applied to
 * @param moves      moves already played, so that engines see repetitions
 * @param depth      maximum depth in plies, 0 for no limit
 * @param timeMillis maximum thinking time, 0 for no limit
 * @param nodes      maximum number of nodes, 0 for no limit
 * @param multiPv    number of alternative lines to report
 */
public record SearchRequest(String startFen, List<Integer> moves, int depth, long timeMillis, long nodes, int multiPv) {
    public SearchRequest {
        if (depth <= 0 && timeMillis <= 0 && nodes <= 0) {
            throw new IllegalArgumentException("A search needs a depth, time or node limit.");
        }
        multiPv = Math.max(1, multiPv);
    }

    public static SearchRequest of(ChessGame game, int depth, long timeMillis, int multiPv) {
        return new SearchRequest(game.startFen(), game.moves(), depth, timeMillis, 0, multiPv);
    }

    public static SearchRequest of(String fen, int depth, long timeMillis, int multiPv) {
        return new SearchRequest(fen, List.of(), depth, timeMillis, 0, multiPv);
    }

    public Position position() {
        Position p = Position.fromFen(startFen);
        for (int m : moves) {
            p.make(m);
        }
        return p;
    }
}
