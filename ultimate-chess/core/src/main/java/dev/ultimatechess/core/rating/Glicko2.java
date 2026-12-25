package dev.ultimatechess.core.rating;

/**
 * The Glicko-2 rating system by Mark Glickman (http://www.glicko.net/glicko/glicko2.pdf).
 *
 * <p>Every rated game is treated as its own rating period, and the rating deviation grows with the
 * time since a player's last game, so ratings update immediately after each result.
 */
public final class Glicko2 {
    public static final double START_RATING = 1200;
    public static final double START_DEVIATION = 350;
    public static final double START_VOLATILITY = 0.06;
    /** Ratings above this deviation are shown with a question mark and stay off the leaderboard. */
    public static final double PROVISIONAL_DEVIATION = 110;

    private static final double SCALE = 173.7178;
    private static final double TAU = 0.5;
    private static final double EPSILON = 1e-6;
    private static final double MIN_DEVIATION = 45;
    /** Days after which an established rating (RD 60) has become as uncertain as a new one. */
    private static final double FULL_DECAY_DAYS = 730;
    private static final double DECAY_PER_DAY = (START_DEVIATION * START_DEVIATION - 60 * 60) / FULL_DECAY_DAYS;

    private Glicko2() {
    }

    /** A player's strength: rating, uncertainty (RD) and volatility. */
    public record Rating(double rating, double deviation, double volatility) {
        public static final Rating INITIAL = new Rating(START_RATING, START_DEVIATION, START_VOLATILITY);

        public boolean isProvisional() {
            return deviation > PROVISIONAL_DEVIATION;
        }

        public int rounded() {
            return (int) Math.round(rating);
        }

        /** Increases the uncertainty after a period of inactivity. */
        public Rating afterInactivity(double days) {
            if (days <= 0) {
                return this;
            }
            double rd = Math.min(START_DEVIATION, Math.sqrt(deviation * deviation + DECAY_PER_DAY * days));
            return new Rating(rating, Math.max(deviation, rd), volatility);
        }
    }

    /** New rating of {@code player} after one game against {@code opponent} (score 1, 0.5 or 0). */
    public static Rating update(Rating player, Rating opponent, double score) {
        return update(player, new Rating[]{opponent}, new double[]{score});
    }

    /** General form with several games in one rating period. */
    public static Rating update(Rating player, Rating[] opponents, double[] scores) {
        double mu = (player.rating() - 1500) / SCALE;
        double phi = player.deviation() / SCALE;
        double sigma = player.volatility();
        if (opponents.length == 0) {
            return new Rating(player.rating(), Math.min(START_DEVIATION, SCALE * Math.sqrt(phi * phi + sigma * sigma)), sigma);
        }
        double vInverse = 0;
        double sum = 0;
        for (int j = 0; j < opponents.length; j++) {
            double muJ = (opponents[j].rating() - 1500) / SCALE;
            double g = g(opponents[j].deviation() / SCALE);
            double e = 1 / (1 + Math.exp(-g * (mu - muJ)));
            vInverse += g * g * e * (1 - e);
            sum += g * (scores[j] - e);
        }
        double v = 1 / vInverse;
        double delta = v * sum;
        double newSigma = volatility(delta, phi, v, sigma);
        double phiStar = Math.sqrt(phi * phi + newSigma * newSigma);
        double newPhi = 1 / Math.sqrt(1 / (phiStar * phiStar) + 1 / v);
        double newMu = mu + newPhi * newPhi * sum;
        double rd = Math.max(MIN_DEVIATION, Math.min(START_DEVIATION, newPhi * SCALE));
        return new Rating(Math.max(100, newMu * SCALE + 1500), rd, newSigma);
    }

    private static double g(double phi) {
        return 1 / Math.sqrt(1 + 3 * phi * phi / (Math.PI * Math.PI));
    }

    private static double volatility(double delta, double phi, double v, double sigma) {
        double a = Math.log(sigma * sigma);
        double upper = a;
        double lower;
        if (delta * delta > phi * phi + v) {
            lower = Math.log(delta * delta - phi * phi - v);
        } else {
            int k = 1;
            while (f(a - k * TAU, delta, phi, v, a) < 0) {
                k++;
            }
            lower = a - k * TAU;
        }
        double fUpper = f(upper, delta, phi, v, a);
        double fLower = f(lower, delta, phi, v, a);
        for (int i = 0; i < 100 && Math.abs(lower - upper) > EPSILON; i++) {
            double c = upper + (upper - lower) * fUpper / (fLower - fUpper);
            double fC = f(c, delta, phi, v, a);
            if (fC * fLower <= 0) {
                upper = lower;
                fUpper = fLower;
            } else {
                fUpper /= 2;
            }
            lower = c;
            fLower = fC;
        }
        return Math.exp(upper / 2);
    }

    private static double f(double x, double delta, double phi, double v, double a) {
        double ex = Math.exp(x);
        double d = phi * phi + v + ex;
        return ex * (delta * delta - phi * phi - v - ex) / (2 * d * d) - (x - a) / (TAU * TAU);
    }

    /** Expected score of a player, also taking both uncertainties into account. */
    public static double expectedScore(Rating player, Rating opponent) {
        double combined = Math.sqrt(player.deviation() * player.deviation() + opponent.deviation() * opponent.deviation());
        double g = g(combined / SCALE);
        return 1 / (1 + Math.exp(-g * (player.rating() - opponent.rating()) / SCALE));
    }
}
