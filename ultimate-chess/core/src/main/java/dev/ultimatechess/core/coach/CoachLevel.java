package dev.ultimatechess.core.coach;

/** How the coach talks to the player. */
public enum CoachLevel {
    BEGINNER("Beginner", "Plain words, no engine numbers, every term is explained."),
    INTERMEDIATE("Intermediate", "Names the tactical ideas and shows short lines."),
    ADVANCED("Advanced", "Adds evaluations, longer lines and positional concepts."),
    EXPERT("Expert", "Compact, concrete analysis with exact evaluations.");

    private final String label;
    private final String description;

    CoachLevel(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }

    public boolean showsNumbers() {
        return this == ADVANCED || this == EXPERT;
    }

    /** Longest engine line to print, in plies. */
    public int lineLength() {
        return switch (this) {
            case BEGINNER -> 2;
            case INTERMEDIATE -> 4;
            case ADVANCED -> 7;
            case EXPERT -> 10;
        };
    }
}
