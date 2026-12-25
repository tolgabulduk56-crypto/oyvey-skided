package dev.ultimatechess.core.library;

import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.RatingCategory;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Search criteria of the game library.
 *
 * @param text     matches player names, openings and ECO codes; empty for everything
 * @param category null for every time control
 * @param source   null for every source
 */
public record GameFilter(String text, Outcome outcome, RatingCategory category, GameRecord.Source source) implements Predicate<GameRecord> {
    /** Result from the local player's point of view. */
    public enum Outcome {
        ANY("All results"), WIN("Wins"), DRAW("Draws"), LOSS("Losses");

        private final String label;

        Outcome(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public static final GameFilter ALL = new GameFilter("", Outcome.ANY, null, null);

    @Override
    public boolean test(GameRecord g) {
        if (category != null && g.category() != category || source != null && g.source() != source) {
            return false;
        }
        boolean matches = switch (outcome) {
            case ANY -> true;
            case WIN -> g.outcome() > 0;
            case LOSS -> g.outcome() < 0;
            case DRAW -> g.result() == GameResult.DRAW;
        };
        if (!matches) {
            return false;
        }
        String haystack = (g.white() + " " + g.black() + " " + g.eco() + " " + g.opening()).toLowerCase(Locale.ROOT);
        for (String word : text.toLowerCase(Locale.ROOT).trim().split("\\s+")) {
            if (!haystack.contains(word)) {
                return false;
            }
        }
        return true;
    }
}
