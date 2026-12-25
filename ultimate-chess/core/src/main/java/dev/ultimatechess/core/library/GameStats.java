package dev.ultimatechess.core.library;

import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.GameResult;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Results of the local player over a set of games. Games without a local player do not count.
 *
 * @param streak     wins in a row up to the latest game, negative for losses
 * @param bestStreak most wins in a row
 * @param won        how games were won
 * @param lost       how games were lost
 * @param moves      average number of full moves
 */
public record GameStats(Group total, List<Group> colors, List<Group> categories, List<Group> sources, List<Group> opponents, int streak, int bestStreak,
                        Map<EndReason, Integer> won, Map<EndReason, Integer> lost, double moves) {
    /** Results that belong together. */
    public record Group(String name, int wins, int draws, int losses) {
        public int games() {
            return wins + draws + losses;
        }

        /** Points per game from 0 to 1. */
        public double score() {
            return games() == 0 ? 0 : (wins + draws * 0.5) / games();
        }

        private Group add(int outcome) {
            return new Group(name, wins + (outcome > 0 ? 1 : 0), draws + (outcome == 0 ? 1 : 0), losses + (outcome < 0 ? 1 : 0));
        }
    }

    public static GameStats of(Collection<GameRecord> all) {
        List<GameRecord> games = new ArrayList<>();
        for (GameRecord g : all) {
            if (g.playerSide() >= 0 && g.result().isDecided() && g.result() != GameResult.ABORTED) {
                games.add(g);
            }
        }
        games.sort(Comparator.comparingLong(GameRecord::time));
        Group total = new Group("All games", 0, 0, 0);
        int streak = 0;
        int best = 0;
        long plies = 0;
        Map<EndReason, Integer> won = new EnumMap<>(EndReason.class);
        Map<EndReason, Integer> lost = new EnumMap<>(EndReason.class);
        for (GameRecord g : games) {
            int o = g.outcome();
            total = total.add(o);
            streak = o == 0 ? 0 : o > 0 ? Math.max(streak, 0) + 1 : Math.min(streak, 0) - 1;
            best = Math.max(best, streak);
            plies += g.plies();
            if (o != 0) {
                (o > 0 ? won : lost).merge(g.reason(), 1, Integer::sum);
            }
        }
        return new GameStats(total, group(games, g -> g.playerSide() == 0 ? "With White" : "With Black", false), group(games, g -> g.category().label(), false),
                group(games, g -> g.source().label(), true), group(games, GameRecord::opponent, true), streak, best, won, lost, games.isEmpty() ? 0 : plies / 2.0 / games.size());
    }

    private static List<Group> group(List<GameRecord> games, Function<GameRecord, String> key, boolean byCount) {
        Map<String, Group> map = new LinkedHashMap<>();
        for (GameRecord g : games) {
            String name = key.apply(g);
            map.put(name, map.getOrDefault(name, new Group(name, 0, 0, 0)).add(g.outcome()));
        }
        List<Group> out = new ArrayList<>(map.values());
        out.sort(byCount ? Comparator.comparingInt(Group::games).reversed().thenComparing(Group::name) : Comparator.comparing(Group::name).reversed());
        return out;
    }
}
