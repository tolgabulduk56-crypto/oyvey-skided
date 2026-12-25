package dev.ultimatechess.core.puzzles;

import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import java.util.List;

/**
 * A tactical task.
 *
 * @param fen      position before {@code setup}
 * @param setup    opponent's move that creates the task, or {@link Move#NONE}
 * @param solution moves starting with the player's first move, alternating with forced replies
 * @param accepted other first moves that count as solved (used by puzzles from the player's games)
 * @param origin   where it comes from
 */
public record Puzzle(String id, String fen, int setup, List<Integer> solution, List<Integer> accepted, int rating,
                     List<String> themes, Origin origin, String note) {
    /** Source of a puzzle. */
    public enum Origin { COLLECTION, OWN_GAME, GENERATED, CHESS_COM }

    /** Position the player has to solve. */
    public Position start() {
        Position p = Position.fromFen(fen);
        if (setup != Move.NONE) {
            p.make(setup);
        }
        return p;
    }

    /** Side that has to find the solution. */
    public int side() {
        return start().sideToMove();
    }

    /** Number of moves the player has to find. */
    public int length() {
        return (solution.size() + 1) / 2;
    }
}
