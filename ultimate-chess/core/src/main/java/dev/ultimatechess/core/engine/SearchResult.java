package dev.ultimatechess.core.engine;

import dev.ultimatechess.core.chess.Move;
import java.util.List;

/**
 * Outcome of a search. Scores are relative to the side to move.
 *
 * @param lines best line first; empty only when the side to move has no legal move
 */
public record SearchResult(List<Line> lines, int depth, long nodes) {
    /** One principal variation. */
    public record Line(Score score, List<Integer> moves, int depth) {
        public int firstMove() {
            return moves.isEmpty() ? Move.NONE : moves.get(0);
        }
    }

    public int bestMove() {
        return lines.isEmpty() ? Move.NONE : lines.get(0).firstMove();
    }

    public Score score() {
        return lines.isEmpty() ? Score.EQUAL : lines.get(0).score();
    }
}
