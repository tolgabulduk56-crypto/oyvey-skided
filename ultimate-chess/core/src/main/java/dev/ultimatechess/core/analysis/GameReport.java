package dev.ultimatechess.core.analysis;

import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.engine.Score;
import java.util.ArrayList;
import java.util.List;

/**
 * A complete, free game review.
 *
 * @param engine      engine that produced the evaluations
 * @param evaluations White's evaluation of every position, one more entry than there are moves
 */
public record GameReport(String engine, int depth, List<MoveReview> moves, List<Score> evaluations,
                         SideSummary white, SideSummary black, String eco, String opening) {
    public SideSummary side(int color) {
        return color == Position.WHITE ? white : black;
    }

    /** White's expected result (0-1) after {@code ply} half-moves. */
    public double whiteWin(int ply) {
        return evaluations.isEmpty() ? 0.5 : WinProbability.of(evaluations.get(Math.max(0, Math.min(ply, evaluations.size() - 1))));
    }

    /** The moments that decided the game, in playing order. */
    public List<MoveReview> criticalMoments() {
        List<MoveReview> out = new ArrayList<>();
        for (MoveReview m : moves) {
            if (m.critical()) {
                out.add(m);
            }
        }
        return out;
    }
}
