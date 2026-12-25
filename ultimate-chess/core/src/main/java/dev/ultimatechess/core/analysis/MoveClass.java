package dev.ultimatechess.core.analysis;

/** Move classifications shown in the game review, from best to worst. */
public enum MoveClass {
    BRILLIANT("Brilliant", "!!", 0xFF26C2A3, "A sound piece sacrifice that is the best or nearly the best move"),
    GREAT("Great Move", "!", 0xFF749BBF, "The only move that keeps the result; every alternative is clearly worse"),
    BEST("Best Move", "\u2605", 0xFF81B64C, "The engine's first choice"),
    EXCELLENT("Excellent", "+", 0xFF81B64C, "Almost as good as the best move"),
    GOOD("Good", "\u2713", 0xFF95B776, "A decent move, although there were better ones"),
    BOOK("Book", "B", 0xFFD5A47D, "A known opening move"),
    INACCURACY("Inaccuracy", "?!", 0xFFF7C631, "A weak move that gives away part of the position"),
    MISS("Miss", "x", 0xFFFF7769, "The opponent's mistake was not punished"),
    MISTAKE("Mistake", "?", 0xFFFFA459, "A bad move that noticeably worsens the position"),
    BLUNDER("Blunder", "??", 0xFFFA412D, "A very bad move that loses material or the game");

    private final String label;
    private final String symbol;
    private final int color;
    private final String meaning;

    MoveClass(String label, String symbol, int color, String meaning) {
        this.label = label;
        this.symbol = symbol;
        this.color = color;
        this.meaning = meaning;
    }

    public String label() {
        return label;
    }

    public String symbol() {
        return symbol;
    }

    /** ARGB display color. */
    public int color() {
        return color;
    }

    public String meaning() {
        return meaning;
    }

    /** Moves the coach should talk about. */
    public boolean isError() {
        return this == INACCURACY || this == MISTAKE || this == MISS || this == BLUNDER;
    }

    public boolean isSerious() {
        return this == MISTAKE || this == MISS || this == BLUNDER;
    }
}
