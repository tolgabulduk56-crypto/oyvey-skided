package dev.ultimatechess.core.chess;

/** Every category has its own independent rating. */
public enum RatingCategory {
    BULLET("Bullet"),
    BLITZ("Blitz"),
    RAPID("Rapid"),
    CLASSICAL("Classical");

    private final String label;

    RatingCategory(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
