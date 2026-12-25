package dev.ultimatechess.core.bots;

/**
 * Playing strength of an AI opponent. The simulated ratings were calibrated by letting the bots play
 * matches against Stockfish's rating-limited mode (see docs/AI.md).
 *
 * @see BotPlayer
 */
public enum Difficulty {
    ROOKIE("Rookie", 800, 4, 30, 54, 0.012, 30, 200, 4),
    CASUAL("Casual", 1200, 6, 16, 19, 0.004, 26, 300, 6),
    CLUB("Club Player", 1600, 9, 10, 11, 0.001, 22, 500, 10),
    EXPERT("Expert", 2000, 12, 7, 6, 0, 17, 900, 16),
    MASTER("Master", 2400, 15, 5, 3, 0, 12, 1600, 40),
    LEGEND("Legend", 2800, 20, 4, 0, 0, 8, 2600, 60);

    private final String label;
    private final int rating;
    final int depth;
    final int candidates;
    /** Standard deviation of the misjudgement added to every candidate, in centipawns. */
    final double noise;
    /** Chance to overlook the opponent's best reply altogether. */
    final double oversight;
    /** Centipawns a move that perfectly matches the champion's taste may be worse than the best one. */
    final double style;
    final long timeMillis;
    /** Half-moves for which the opening repertoire is followed. */
    final int bookPlies;

    Difficulty(String label, int rating, int depth, int candidates, double noise, double oversight, double style,
               long timeMillis, int bookPlies) {
        this.label = label;
        this.rating = rating;
        this.depth = depth;
        this.candidates = candidates;
        this.noise = noise;
        this.oversight = oversight;
        this.style = style;
        this.timeMillis = timeMillis;
        this.bookPlies = bookPlies;
    }

    public String label() {
        return label;
    }

    /** Simulated rating shown next to the bot's name. */
    public int rating() {
        return rating;
    }
}
