package dev.ultimatechess.core.rating;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ultimatechess.core.rating.Glicko2.Rating;
import org.junit.jupiter.api.Test;

class Glicko2Test {
    /** The worked example from Mark Glickman's paper "Example of the Glicko-2 system". */
    @Test
    void matchesThePublishedExample() {
        Rating after = Glicko2.update(new Rating(1500, 200, 0.06),
                new Rating[]{new Rating(1400, 30, 0.06), new Rating(1550, 100, 0.06), new Rating(1700, 300, 0.06)},
                new double[]{1, 0, 0});
        assertEquals(1464.06, after.rating(), 0.02);
        assertEquals(151.52, after.deviation(), 0.02);
        assertEquals(0.05999, after.volatility(), 0.00002);
    }

    @Test
    void newPlayersMoveFasterAndDrawsBetweenEqualsChangeNothing() {
        Rating settled = new Rating(1200, 60, 0.06);
        double jump = Glicko2.update(Rating.INITIAL, settled, 1).rating() - 1200;
        double step = Glicko2.update(settled, settled, 1).rating() - 1200;
        assertTrue(jump > 100 && step > 3 && step < 25, jump + " / " + step);
        assertEquals(1200, Glicko2.update(settled, settled, 0.5).rating(), 0.001);
        assertEquals(0.5, Glicko2.expectedScore(settled, settled), 1e-9);
    }

    @Test
    void uncertaintyGrowsWithInactivityButStaysBounded() {
        Rating settled = new Rating(1600, 60, 0.06);
        assertTrue(settled.afterInactivity(30).deviation() > 60);
        assertEquals(350, settled.afterInactivity(5000).deviation(), 0.001);
        assertEquals(1600, settled.afterInactivity(5000).rating());
    }
}
