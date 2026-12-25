package dev.ultimatechess.core.analysis;

import dev.ultimatechess.core.engine.Score;

/**
 * Converts engine scores into expected results between 0 (certain loss) and 1 (certain win).
 *
 * <p>The logistic curve is the one published by Lichess, fitted on millions of human games
 * (https://lichess.org/page/accuracy). It makes a swing of one pawn matter a lot in an equal position
 * and very little in a completely winning one, just as it does in practice.
 */
public final class WinProbability {
    private static final double SLOPE = 0.00368208;

    private WinProbability() {
    }

    public static double of(Score score) {
        if (score.mate()) {
            return score.winning() ? 1 : 0;
        }
        return 1 / (1 + Math.exp(-SLOPE * score.centipawns()));
    }

    /** Accuracy of a single move from 0 to 100, given the expected result before and after it. */
    public static double moveAccuracy(double before, double after) {
        if (after >= before) {
            return 100;
        }
        double drop = (before - after) * 100;
        double raw = 103.1668100711649 * Math.exp(-0.04354415386753951 * drop) - 3.166924740191411;
        return Math.max(0, Math.min(100, raw + 1));
    }

    /** Plain-English verdict for a position. */
    public static String verdict(double white) {
        if (white >= 0.90) {
            return "White is winning";
        }
        if (white >= 0.68) {
            return "White is clearly better";
        }
        if (white >= 0.56) {
            return "White is slightly better";
        }
        if (white > 0.44) {
            return "Equal position";
        }
        if (white > 0.32) {
            return "Black is slightly better";
        }
        return white > 0.10 ? "Black is clearly better" : "Black is winning";
    }
}
