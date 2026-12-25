package dev.ultimatechess.client.game;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Position;

/** Anything a board can show: a running game, a replay or a lesson. */
public interface BoardSource {
    ChessGame game();

    /** Number of half moves shown; smaller than the game's length while looking back. */
    default int shownPly() {
        return game().size();
    }

    default Position position() {
        return game().position();
    }

    String name(int side);

    /** Rating or another short remark below the name; may be empty. */
    default String detail(int side) {
        return "";
    }

    /** Remaining time in milliseconds, or -1 without a clock. */
    default long clock(int side) {
        return -1;
    }

    /** The side whose clock is running, or -1. */
    default int running() {
        return -1;
    }

    /** One line about what is happening. */
    String status();

    /** Whether the person at this computer may move the pieces of a side now. */
    default boolean controls(int side) {
        return false;
    }

    /** @return whether the move was accepted */
    default boolean play(int move) {
        return false;
    }

    /** Called 20 times per second. */
    default void tick() {
    }
}
