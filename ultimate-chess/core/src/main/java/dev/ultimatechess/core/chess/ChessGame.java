package dev.ultimatechess.core.chess;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A game in progress or finished: start position, moves, and automatic end detection. */
public final class ChessGame {
    /** One played move. {@code clockMillis} is the mover's remaining time, or -1 when unknown. */
    public record Ply(int move, String san, long clockMillis, String fenAfter) {
    }

    private final String startFen;
    private final Position position;
    private final List<Ply> plies = new ArrayList<>();
    private GameResult result = GameResult.ONGOING;
    private EndReason reason = EndReason.NONE;

    public ChessGame() {
        this(Position.START_FEN);
    }

    public ChessGame(String startFen) {
        this.position = Position.fromFen(startFen);
        this.startFen = startFen;
        detectEnd();
    }

    public String startFen() {
        return startFen;
    }

    public boolean isStandardStart() {
        return startFen.equals(Position.START_FEN);
    }

    /** Live position; treat as read-only and use {@link Position#copy()} before experimenting. */
    public Position position() {
        return position;
    }

    public List<Ply> plies() {
        return Collections.unmodifiableList(plies);
    }

    public int size() {
        return plies.size();
    }

    public GameResult result() {
        return result;
    }

    public EndReason reason() {
        return reason;
    }

    public boolean isOver() {
        return result != GameResult.ONGOING;
    }

    public int sideToMove() {
        return position.sideToMove();
    }

    public int lastMove() {
        return plies.isEmpty() ? Move.NONE : plies.get(plies.size() - 1).move();
    }

    /** Plays a move if it is legal and the game is still running. */
    public boolean play(int move, long clockMillis) {
        if (isOver() || !position.isLegal(move)) {
            return false;
        }
        String san = San.format(position, move);
        position.make(move);
        plies.add(new Ply(move, san, clockMillis, position.toFen()));
        detectEnd();
        return true;
    }

    public boolean play(int move) {
        return play(move, -1);
    }

    /** Removes the last {@code count} plies, reopening the game. */
    public void takeBack(int count) {
        for (int i = 0; i < count && !plies.isEmpty(); i++) {
            position.unmake();
            plies.remove(plies.size() - 1);
        }
        result = GameResult.ONGOING;
        reason = EndReason.NONE;
        detectEnd();
    }

    public void finish(GameResult result, EndReason reason) {
        if (!isOver()) {
            this.result = result;
            this.reason = reason;
        }
    }

    /** Replaces the outcome with the one a server announced. */
    public void settle(GameResult result, EndReason reason) {
        this.result = result;
        this.reason = reason;
    }

    /** Corrects the remaining time stored with a half move. */
    public void setClock(int ply, long millis) {
        Ply p = plies.get(ply);
        plies.set(ply, new Ply(p.move(), p.san(), millis, p.fenAfter()));
    }

    public void resign(int side) {
        finish(GameResult.winFor(side ^ 1), EndReason.RESIGNATION);
    }

    /** Ends the game because {@code side} ran out of time. */
    public void flag(int side) {
        if (position.hasMatingMaterial(side ^ 1)) {
            finish(GameResult.winFor(side ^ 1), EndReason.TIMEOUT);
        } else {
            finish(GameResult.DRAW, EndReason.TIMEOUT_VS_INSUFFICIENT);
        }
    }

    private void detectEnd() {
        if (!position.hasLegalMoves()) {
            if (position.inCheck()) {
                finish(GameResult.winFor(position.sideToMove() ^ 1), EndReason.CHECKMATE);
            } else {
                finish(GameResult.DRAW, EndReason.STALEMATE);
            }
        } else if (position.isInsufficientMaterial()) {
            finish(GameResult.DRAW, EndReason.INSUFFICIENT_MATERIAL);
        } else if (position.repetitions() >= 3) {
            finish(GameResult.DRAW, EndReason.THREEFOLD);
        } else if (position.halfmoveClock() >= 100) {
            finish(GameResult.DRAW, EndReason.FIFTY_MOVES);
        }
    }

    /** Position after {@code ply} half-moves, with history so that repetitions are preserved. */
    public Position positionAt(int ply) {
        Position p = Position.fromFen(startFen);
        for (int i = 0; i < ply && i < plies.size(); i++) {
            p.make(plies.get(i).move());
        }
        return p;
    }

    public List<Integer> moves() {
        List<Integer> out = new ArrayList<>(plies.size());
        for (Ply p : plies) {
            out.add(p.move());
        }
        return out;
    }

    /** "White wins by checkmate", "Draw by stalemate"... */
    public String outcomeText() {
        return describe(result, reason);
    }

    public static String describe(GameResult result, EndReason reason) {
        String why = reason == null || reason.text().isEmpty() ? "" : " " + reason.text();
        return switch (result) {
            case WHITE_WINS -> "White wins" + why;
            case BLACK_WINS -> "Black wins" + why;
            case DRAW -> reason == EndReason.TIMEOUT_VS_INSUFFICIENT ? "Draw: " + reason.text() : "Draw" + why;
            case ABORTED -> "Game aborted";
            case ONGOING -> "In progress";
        };
    }
}
