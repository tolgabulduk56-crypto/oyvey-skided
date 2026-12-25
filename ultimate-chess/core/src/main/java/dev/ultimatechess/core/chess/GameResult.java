package dev.ultimatechess.core.chess;

/** Outcome of a game, from White's point of view. */
public enum GameResult {
    ONGOING("*"),
    WHITE_WINS("1-0"),
    BLACK_WINS("0-1"),
    DRAW("1/2-1/2"),
    /** Stopped before it really started; never counted anywhere. */
    ABORTED("*");

    private final String pgn;

    GameResult(String pgn) {
        this.pgn = pgn;
    }

    public String pgn() {
        return pgn;
    }

    public boolean isDecided() {
        return this == WHITE_WINS || this == BLACK_WINS || this == DRAW;
    }

    public static GameResult winFor(int color) {
        return color == Position.WHITE ? WHITE_WINS : BLACK_WINS;
    }

    /** 1 for a win, 0.5 for a draw and 0 for a loss of {@code color}. */
    public double scoreFor(int color) {
        return switch (this) {
            case WHITE_WINS -> color == Position.WHITE ? 1 : 0;
            case BLACK_WINS -> color == Position.BLACK ? 1 : 0;
            default -> 0.5;
        };
    }

    public static GameResult fromPgn(String text) {
        return switch (text == null ? "" : text.trim()) {
            case "1-0" -> WHITE_WINS;
            case "0-1" -> BLACK_WINS;
            case "1/2-1/2", "1/2" -> DRAW;
            default -> ONGOING;
        };
    }
}
