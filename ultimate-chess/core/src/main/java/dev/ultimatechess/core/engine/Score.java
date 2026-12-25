package dev.ultimatechess.core.engine;

/**
 * An engine score from the point of view of one side.
 *
 * @param centipawns value in hundredths of a pawn; 0 when {@code mate} is true
 * @param mate       whether this is a forced mate score
 * @param mateIn     moves until mate, always positive; 0 when the board already shows checkmate
 * @param winning    for mate scores: true when this side delivers the mate
 */
public record Score(int centipawns, boolean mate, int mateIn, boolean winning) {
    public static final Score EQUAL = cp(0);
    /** The side this score belongs to has been checkmated. */
    public static final Score CHECKMATED = new Score(0, true, 0, false);
    private static final int MATE_VALUE = 10_000;

    public static Score cp(int centipawns) {
        return new Score(centipawns, false, 0, false);
    }

    /** UCI convention: positive when this side mates, negative or zero when it gets mated. */
    public static Score mate(int moves) {
        return new Score(0, true, Math.abs(moves), moves > 0);
    }

    public Score negate() {
        return mate ? new Score(0, true, mateIn, !winning) : cp(-centipawns);
    }

    public boolean isWinningMate() {
        return mate && winning;
    }

    public boolean isLosingMate() {
        return mate && !winning;
    }

    /** A single comparable number; mates map to values beyond any normal evaluation. */
    public int value() {
        if (!mate) {
            return Math.max(-MATE_VALUE + 1000, Math.min(MATE_VALUE - 1000, centipawns));
        }
        int v = MATE_VALUE - Math.min(500, mateIn);
        return winning ? v : -v;
    }

    /** "+1.25", "-0.40", "M4", "-M2" or "#" when it is already checkmate. */
    public String format() {
        if (mate) {
            return mateIn == 0 ? "#" : (winning ? "M" : "-M") + mateIn;
        }
        return String.format(java.util.Locale.ROOT, "%s%d.%02d", centipawns > 0 ? "+" : centipawns < 0 ? "-" : "",
                Math.abs(centipawns) / 100, Math.abs(centipawns) % 100);
    }

    /** At most four characters without a sign: "0.4", "12", "M3". */
    public String shortFormat() {
        int v = Math.abs(centipawns);
        return mate ? mateIn == 0 ? "#" : "M" + mateIn : v >= 995 ? String.valueOf(Math.round(v / 100f)) : String.format(java.util.Locale.ROOT, "%.1f", v / 100f);
    }

    @Override
    public String toString() {
        return format();
    }
}
