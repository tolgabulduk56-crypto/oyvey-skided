package dev.ultimatechess.core.analysis;

import dev.ultimatechess.core.engine.Score;
import java.util.List;

/**
 * Everything the review knows about one played move. All scores and win chances are from the point of
 * view of the player who made the move.
 *
 * @param ply          index of the move in the game, starting at 0
 * @param side         {@code Position.WHITE} or {@code Position.BLACK}
 * @param best         evaluation when the best move is played
 * @param played       evaluation after the move that was actually played
 * @param winBest      expected result (0-1) with the best move
 * @param winPlayed    expected result (0-1) after the played move
 * @param cpLoss       centipawns lost, capped at 1000
 * @param bestLine     best continuation, starting with the best move
 * @param reply        opponent's best continuation after the played move
 * @param alternatives other candidate lines, best first (the best move included)
 * @param forced       the player had only one legal move
 * @param opening      name of the opening position reached by this move, or null
 */
public record MoveReview(int ply, int move, String san, int side, MoveClass type, Score best, Score played,
                         double winBest, double winPlayed, int cpLoss, double accuracy, int bestMove, String bestSan,
                         List<Integer> bestLine, List<Integer> reply, List<Alternative> alternatives,
                         GamePhase phase, boolean forced, boolean critical, String opening) {
    /** Another candidate move with its evaluation. */
    public record Alternative(Score score, List<Integer> line) {
    }

    public double winLoss() {
        return Math.max(0, winBest - winPlayed);
    }

    public boolean isBest() {
        return move == bestMove;
    }

    /** "12." for White, "12..." for Black. */
    public static String numbering(int ply, int firstMoveNumber, boolean whiteStarts) {
        int index = whiteStarts ? ply : ply + 1;
        return (firstMoveNumber + index / 2) + (index % 2 == 0 ? "." : "...");
    }
}
