package dev.ultimatechess.client.game;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.sound.Sounds;
import dev.ultimatechess.core.chess.ChessClock;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.library.GameRecord;

/** A game that is being played or was just finished. */
public abstract class GameSession implements BoardSource {
    protected ChessGame game;
    protected final ChessClock clock;
    protected final TimeControl control;
    protected final String[] names = new String[2];
    protected final int[] ratings = new int[2];
    /** Set once the finished game is stored in the library. */
    String recordId;
    private boolean closed;
    private boolean warned;
    private final long startedAt = System.currentTimeMillis();

    protected GameSession(ChessGame game, TimeControl control) {
        this.game = game;
        this.control = control;
        this.clock = new ChessClock(control);
    }

    @Override
    public ChessGame game() {
        return game;
    }

    public TimeControl control() {
        return control;
    }

    public ChessClock clock() {
        return clock;
    }

    public long startedAt() {
        return startedAt;
    }

    @Override
    public String name(int side) {
        return names[side];
    }

    public int rating(int side) {
        return ratings[side];
    }

    @Override
    public String detail(int side) {
        return ratings[side] > 0 ? String.valueOf(ratings[side]) : "";
    }

    @Override
    public long clock(int side) {
        return clock.isUnlimited() ? -1 : clock.remaining(side, now());
    }

    @Override
    public int running() {
        return clock.running();
    }

    /** The side of the person at this computer, or -1 when there is none or both. */
    public abstract int playerSide();

    public abstract GameRecord.Source source();

    public boolean isRanked() {
        return false;
    }

    /** Whether hints and analysis are allowed while the game runs. */
    public boolean allowsHelp() {
        return false;
    }

    public boolean isOver() {
        return game.isOver();
    }

    /** Clock time. It stands still while a singleplayer world is paused. */
    protected long now() {
        return Chess.sessions().time();
    }

    /** Applies a move that is known to be legal and handles the clock. */
    protected final boolean apply(int move) {
        long now = now();
        int side = game.sideToMove();
        if (!game.play(move, clock.isUnlimited() ? -1 : clock.remaining(side, now) + control.incrementSeconds() * 1000L)) {
            return false;
        }
        if (!clock.isUnlimited()) {
            if (game.size() == 1) {
                // Clocks start after White's first move.
                clock.start(side ^ 1, now);
            } else {
                clock.press(now);
            }
            if (game.isOver()) {
                clock.stop(now);
            }
        }
        return true;
    }

    @Override
    public void tick() {
        if (isOver()) {
            return;
        }
        long now = now();
        if (runsOwnClock() && clock.flagged(now)) {
            int side = clock.running();
            clock.stop(now);
            game.flag(side);
        }
        int side = clock.running();
        if (side >= 0 && !clock.isUnlimited() && (playerSide() == side || playerSide() < 0 && controls(side))) {
            long left = clock.remaining(side, now);
            if (left < 10_000 && !warned && control.baseSeconds() >= 30) {
                warned = true;
                Sounds.LOW_TIME.play();
            }
        }
    }

    /** Online games leave time decisions to the server. */
    protected boolean runsOwnClock() {
        return true;
    }

    public void resign() {
        if (!isOver()) {
            clock.stop(now());
            game.resign(playerSide() >= 0 ? playerSide() : game.sideToMove());
        }
    }

    /** Whether a draw can be offered or claimed right now. */
    public boolean canOfferDraw() {
        return !isOver() && game.size() >= 2;
    }

    public abstract void offerDraw();

    /** The opponent's draw offer waits for an answer. */
    public boolean hasDrawOffer() {
        return false;
    }

    public void declineDraw() {
    }

    public boolean canTakeBack() {
        return false;
    }

    public void takeBack() {
    }

    public boolean canRematch() {
        return isOver();
    }

    public abstract void rematch();

    /** Short message from the opponent or the server, or null. */
    public String notice() {
        return null;
    }

    /** Ends an unfinished game without a result and frees resources. */
    public void close() {
        closed = true;
        clock.stop(now());
    }

    public boolean isClosed() {
        return closed;
    }

    /** Whether the finished game belongs into the library. */
    public boolean isStored() {
        return true;
    }

    /** Id in the library, or null while the game runs. */
    public String recordId() {
        return recordId;
    }

    @Override
    public String status() {
        if (isOver()) {
            return game.outcomeText();
        }
        String check = game.position().inCheck() ? " · Check" : "";
        int side = game.sideToMove();
        if (playerSide() >= 0) {
            return (side == playerSide() ? "Your move" : "Waiting for " + names[side]) + check;
        }
        return (side == Position.WHITE ? "White to move" : "Black to move") + check;
    }

    protected GameRecord record() {
        return GameRecord.of(game, source(), names[0], names[1], ratings[0], ratings[1], playerSide(), control, startedAt);
    }
}
