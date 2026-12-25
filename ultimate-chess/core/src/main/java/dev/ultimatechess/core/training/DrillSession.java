package dev.ultimatechess.core.training;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.engine.Score;
import dev.ultimatechess.core.engine.See;

/** Runs a {@link Drill}: the engine defends and judges whether the goal is still in reach. */
public final class DrillSession {
    /** Where the drill stands. */
    public enum Status { RUNNING, SUCCESS, FAILED }

    private final Drill drill;
    private final ChessGame game;
    private Status status = Status.RUNNING;
    private String message;

    public DrillSession(Drill drill) {
        this.drill = drill;
        this.game = new ChessGame(drill.fen());
        this.message = drill.goal().label() + ".";
    }

    public Drill drill() {
        return drill;
    }

    public ChessGame game() {
        return game;
    }

    public Status status() {
        return status;
    }

    public String message() {
        return message;
    }

    public int movesPlayed() {
        return (game.size() + 1) / 2;
    }

    /**
     * Updates the verdict after a full move.
     *
     * @param evaluation engine score from the player's point of view, or null when not available
     */
    public Status judge(Score evaluation) {
        int us = drill.side();
        if (game.isOver()) {
            boolean won = game.result() == GameResult.winFor(us);
            boolean drawn = game.result() == GameResult.DRAW;
            if (won || drill.goal() == Drill.Goal.DRAW && drawn) {
                return end(Status.SUCCESS, won ? "Checkmate in " + movesPlayed() + " moves. Well done!" : "Draw " + game.reason().text() + ". You held it!");
            }
            return end(Status.FAILED, drawn ? "Draw " + game.reason().text() + ". The win slipped away." : "Checkmated.");
        }
        if (evaluation != null) {
            int value = evaluation.value();
            if (drill.goal() == Drill.Goal.DRAW) {
                if (value < -300) {
                    return end(Status.FAILED, "This position is lost now. Try again and watch the key idea.");
                }
            } else if (value < 120) {
                return end(Status.FAILED, "This position is no longer winning. Try again.");
            } else if (drill.goal() == Drill.Goal.WIN && hasOverwhelmingMaterial(us) && value > 400) {
                return end(Status.SUCCESS, "The position is completely winning. Well done!");
            }
        }
        if (movesPlayed() >= drill.maxMoves()) {
            return drill.goal() == Drill.Goal.DRAW ? end(Status.SUCCESS, "You held the position for " + movesPlayed() + " moves. That is a draw!")
                    : end(Status.FAILED, "Out of moves: the goal was " + drill.maxMoves() + ".");
        }
        return status;
    }

    private Status end(Status s, String text) {
        status = s;
        message = text;
        return s;
    }

    /** The opponent has nothing left to fight with, or a fresh queen decides the game. */
    private boolean hasOverwhelmingMaterial(int us) {
        Position p = game.position();
        int balance = 0;
        for (int type = Position.PAWN; type <= Position.QUEEN; type++) {
            balance += See.VALUE[type] * (p.count(us, type) - p.count(us ^ 1, type));
        }
        boolean promoted = p.count(us, Position.QUEEN) > Position.fromFen(drill.fen()).count(us, Position.QUEEN);
        return balance >= 450 && (promoted || p.count(us ^ 1, Position.PAWN) == 0);
    }
}
