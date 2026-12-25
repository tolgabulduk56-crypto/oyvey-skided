package dev.ultimatechess.core.analysis;

import java.util.Map;

/**
 * Statistics of one player.
 *
 * @param counts          number of moves per classification
 * @param phaseAccuracy   accuracy per phase; phases that were not reached are absent
 * @param bestMoves       moves matching the engine's first choice
 * @param missedTactics   winning tactics that were available but not played
 * @param performance     estimated performance rating, or 0 when the game is too short to judge
 */
public record SideSummary(double accuracy, int averageCentipawnLoss, Map<MoveClass, Integer> counts,
                          Map<GamePhase, Double> phaseAccuracy, int moves, int bestMoves, int missedTactics,
                          int performance) {
    public int count(MoveClass type) {
        return counts.getOrDefault(type, 0);
    }
}
