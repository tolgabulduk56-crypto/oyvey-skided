package dev.ultimatechess.core.coach;

import dev.ultimatechess.core.analysis.MoveClass;
import java.util.List;

/**
 * What the coach says about one move.
 *
 * @param headline one sentence that always makes sense on its own
 * @param sections detailed points; empty for moves that need no discussion
 * @param weakness the habit behind the mistake, or null
 * @param exercise a position to practice, or null
 */
public record Explanation(MoveClass type, String headline, List<Section> sections, Weakness weakness, Exercise exercise) {
    public record Section(String title, String text) {
    }
}
