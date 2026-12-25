package dev.ultimatechess.core.puzzles;

import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;

/** One run through a puzzle: checks the player's moves and plays the replies. */
public final class PuzzleAttempt {
    /** Verdict on a move. */
    public enum Step { WRONG, CORRECT, SOLVED }

    private final Puzzle puzzle;
    private final Position position;
    private int index;
    private int mistakes;
    private int hints;
    private boolean solved;
    private boolean revealed;

    public PuzzleAttempt(Puzzle puzzle) {
        this.puzzle = puzzle;
        this.position = puzzle.start();
    }

    public Puzzle puzzle() {
        return puzzle;
    }

    /** Current position; treat as read-only. */
    public Position position() {
        return position;
    }

    public boolean isSolved() {
        return solved;
    }

    public boolean isRevealed() {
        return revealed;
    }

    /** Solved without a wrong move, hint or solution. */
    public boolean isClean() {
        return solved && mistakes == 0 && hints == 0 && !revealed;
    }

    public int mistakes() {
        return mistakes;
    }

    public boolean isPlayersTurn() {
        return !solved && index % 2 == 0;
    }

    /** Next move of the solution (the player's or the reply), or NONE at the end. */
    public int expected() {
        return index < puzzle.solution().size() ? puzzle.solution().get(index) : Move.NONE;
    }

    /** Tries a legal move. A wrong move leaves the position unchanged. */
    public Step play(int move) {
        if (!isPlayersTurn() || !position.isLegal(move)) {
            return Step.WRONG;
        }
        boolean alternative = index == 0 && puzzle.accepted().contains(move);
        if (move != expected() && !alternative && !mates(move)) {
            mistakes++;
            return Step.WRONG;
        }
        boolean finished = move != expected() || index >= puzzle.solution().size() - 1;
        position.make(move);
        index++;
        if (finished) {
            solved = true;
            return Step.SOLVED;
        }
        return Step.CORRECT;
    }

    /** Plays the opponent's forced reply and returns it. */
    public int reply() {
        int move = expected();
        if (solved || index % 2 == 0 || move == Move.NONE) {
            return Move.NONE;
        }
        position.make(move);
        index++;
        if (index >= puzzle.solution().size()) {
            solved = true;
        }
        return move;
    }

    /** First hint: the piece to move. The attempt no longer counts as clean. */
    public int hint() {
        hints++;
        return expected();
    }

    /** Plays the next solution move on the player's behalf. */
    public int reveal() {
        revealed = true;
        int move = expected();
        if (move != Move.NONE) {
            position.make(move);
            index++;
            solved = index >= puzzle.solution().size();
        }
        return move;
    }

    private boolean mates(int move) {
        position.make(move);
        boolean mate = position.isCheckmate();
        position.unmake();
        return mate;
    }
}
