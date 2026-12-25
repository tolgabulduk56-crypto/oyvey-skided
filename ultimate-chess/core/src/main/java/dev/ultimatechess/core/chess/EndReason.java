package dev.ultimatechess.core.chess;

/** Why a game ended. */
public enum EndReason {
    NONE(""),
    CHECKMATE("by checkmate"),
    RESIGNATION("by resignation"),
    TIMEOUT("on time"),
    ABANDONED("by abandonment"),
    STALEMATE("by stalemate"),
    THREEFOLD("by threefold repetition"),
    FIFTY_MOVES("by the fifty-move rule"),
    INSUFFICIENT_MATERIAL("by insufficient material"),
    TIMEOUT_VS_INSUFFICIENT("timeout vs insufficient material"),
    AGREEMENT("by agreement"),
    ABORTED("game aborted"),
    IMPORTED("");

    private final String text;

    EndReason(String text) {
        this.text = text;
    }

    public String text() {
        return text;
    }
}
