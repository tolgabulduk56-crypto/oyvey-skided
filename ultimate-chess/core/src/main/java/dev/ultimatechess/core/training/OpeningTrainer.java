package dev.ultimatechess.core.training;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.San;
import dev.ultimatechess.core.opening.OpeningBook;
import java.util.List;
import java.util.Random;

/**
 * Practices one opening line. The trainer plays the other side; once the named line ends, both sides
 * continue with moves masters have played, for as long as the book knows the position.
 */
public final class OpeningTrainer {
    /** Reaction to a move of the player. */
    public enum Verdict { CORRECT, PLAYABLE, WRONG }

    private static final int EXTRA_PLIES = 8;

    private final OpeningBook.Opening opening;
    private final int side;
    private final ChessGame game = new ChessGame();
    private final Random random;
    private int mistakes;

    public OpeningTrainer(OpeningBook.Opening opening, int side, Random random) {
        this.opening = opening;
        this.side = side;
        this.random = random;
    }

    public OpeningBook.Opening opening() {
        return opening;
    }

    public int side() {
        return side;
    }

    public ChessGame game() {
        return game;
    }

    public int mistakes() {
        return mistakes;
    }

    /** The move this drill wants next, or NONE when it is finished. */
    public int expected() {
        int ply = game.size();
        if (ply < opening.line().size()) {
            return San.parse(game.position(), opening.line().get(ply));
        }
        if (ply >= opening.line().size() + EXTRA_PLIES) {
            return Move.NONE;
        }
        List<OpeningBook.Continuation> next = OpeningBook.get().continuations(game.position());
        return next.isEmpty() || next.get(0).masters().total() < 10 ? Move.NONE : next.get(0).move();
    }

    public boolean isFinished() {
        return expected() == Move.NONE;
    }

    public boolean isPlayersTurn() {
        return game.sideToMove() == side;
    }

    /** Checks the player's move. Only correct moves are played on the board. */
    public Verdict play(int move) {
        if (move == expected()) {
            game.play(move);
            return Verdict.CORRECT;
        }
        boolean inLine = game.size() < opening.line().size();
        for (OpeningBook.Continuation c : OpeningBook.get().continuations(game.position())) {
            if (c.move() == move && c.masters().total() >= 10) {
                if (!inLine) {
                    game.play(move);
                    return Verdict.CORRECT;
                }
                return Verdict.PLAYABLE;
            }
        }
        mistakes++;
        return Verdict.WRONG;
    }

    /** Plays the opponent's answer and returns it, or NONE at the end of the drill. */
    public int reply() {
        int move = expected();
        if (move == Move.NONE || isPlayersTurn()) {
            return Move.NONE;
        }
        if (game.size() >= opening.line().size()) {
            // Vary among the main answers so that repeating the drill teaches more than one line.
            List<OpeningBook.Continuation> next = OpeningBook.get().continuations(game.position());
            int total = 0;
            int limit = next.get(0).masters().total() / 5;
            for (OpeningBook.Continuation c : next) {
                total += c.masters().total() >= limit ? c.masters().total() : 0;
            }
            int r = random.nextInt(Math.max(1, total));
            for (OpeningBook.Continuation c : next) {
                if (c.masters().total() >= limit && (r -= c.masters().total()) < 0) {
                    move = c.move();
                    break;
                }
            }
        }
        game.play(move);
        return move;
    }
}
