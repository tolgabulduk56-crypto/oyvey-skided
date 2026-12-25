package dev.ultimatechess.server;

import dev.ultimatechess.core.chess.RatingCategory;
import dev.ultimatechess.core.protocol.ServerMessage;
import dev.ultimatechess.core.rating.Glicko2;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Everything the server keeps about one account. */
public final class PlayerData {
    private static final int MAX_HISTORY = 200;

    /** Rating of one category. */
    public static final class Ladder {
        double rating = Glicko2.START_RATING;
        double deviation = Glicko2.START_DEVIATION;
        double volatility = Glicko2.START_VOLATILITY;
        int highest;
        int wins;
        int losses;
        int draws;
        long lastGame;
        List<Integer> history = new ArrayList<>();

        /** Current rating, with the uncertainty that has built up since the last game. */
        Glicko2.Rating current(long now) {
            double days = lastGame == 0 ? 0 : (now - lastGame) / 86_400_000.0;
            return new Glicko2.Rating(rating, deviation, volatility).afterInactivity(days);
        }

        int games() {
            return wins + losses + draws;
        }

        void apply(Glicko2.Rating updated, double score, long now) {
            rating = updated.rating();
            deviation = updated.deviation();
            volatility = updated.volatility();
            lastGame = now;
            wins += score == 1 ? 1 : 0;
            losses += score == 0 ? 1 : 0;
            draws += score == 0.5 ? 1 : 0;
            // The first swings of a new rating say little, so the record starts once it has settled a bit.
            if (games() >= 5 || highest == 0) {
                highest = Math.max(highest, updated.rounded());
            }
            history.add(updated.rounded());
            if (history.size() > MAX_HISTORY) {
                history.remove(0);
            }
        }

        ServerMessage.RatingInfo info(long now) {
            Glicko2.Rating r = current(now);
            return new ServerMessage.RatingInfo(r.rounded(), (int) Math.round(r.deviation()), Math.max(highest, games() == 0 ? r.rounded() : highest),
                    wins, losses, draws, history.size() > 60 ? List.copyOf(history.subList(history.size() - 60, history.size())) : List.copyOf(history));
        }
    }

    final String id;
    String name;
    final long since;
    final Map<RatingCategory, Ladder> ladders = new EnumMap<>(RatingCategory.class);

    public PlayerData(String id, String name, long since) {
        this.id = id;
        this.name = name;
        this.since = since;
    }

    Ladder ladder(RatingCategory category) {
        return ladders.computeIfAbsent(category, k -> new Ladder());
    }

    Map<RatingCategory, ServerMessage.RatingInfo> info(long now) {
        Map<RatingCategory, ServerMessage.RatingInfo> out = new EnumMap<>(RatingCategory.class);
        for (RatingCategory c : RatingCategory.values()) {
            out.put(c, ladder(c).info(now));
        }
        return out;
    }
}
