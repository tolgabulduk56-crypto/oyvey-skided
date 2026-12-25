package dev.ultimatechess.core.bots;

/**
 * How strongly a player is drawn to certain kinds of positions. Every value is a weight between about
 * -1 (avoids it) and 1.2 (loves it); see {@link StyleFeatures} for how each one is measured.
 */
public record StyleProfile(double attack, double sacrifice, double complexity, double trades, double structure, double space,
                           double activity, double safety, double restriction, double endgame, double openness) {
    double score(StyleFeatures f) {
        return attack * f.attack() + sacrifice * f.sacrifice() + complexity * f.complexity() + trades * f.trades()
                + structure * f.structure() + space * f.space() + activity * f.activity() + safety * f.safety()
                + restriction * f.restriction() + endgame * f.endgame() + openness * f.openness();
    }
}
