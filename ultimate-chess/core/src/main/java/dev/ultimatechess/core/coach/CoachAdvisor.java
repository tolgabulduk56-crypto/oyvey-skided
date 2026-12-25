package dev.ultimatechess.core.coach;

import dev.ultimatechess.core.analysis.GamePhase;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Turns the coach's memory into advice and into the numbers of the improvement dashboard. */
public final class CoachAdvisor {
    /** Number of recent games that define the current form. */
    public static final int RECENT = 12;

    /** Development of a habit compared with earlier games. */
    public enum Trend { NEW, IMPROVING, STEADY, WORSE }

    /** A recurring problem, the most costly one first. */
    public record Advice(Weakness weakness, int games, int points, Trend trend, String text) {
    }

    /** Results grouped by some key (opening, opponent, rating band). */
    public record Group(String name, int games, int wins, int draws, int losses, double accuracy) {
        public double score() {
            return games == 0 ? 0 : (wins + draws * 0.5) / games;
        }
    }

    private CoachAdvisor() {
    }

    private static List<CoachProfile.Entry> recent(CoachProfile p, int skip, int count) {
        List<CoachProfile.Entry> all = p.games();
        int to = Math.max(0, all.size() - skip);
        return all.subList(Math.max(0, to - count), to);
    }

    public static List<Advice> advice(CoachProfile profile) {
        List<CoachProfile.Entry> now = recent(profile, 0, RECENT);
        List<CoachProfile.Entry> earlier = recent(profile, RECENT, RECENT);
        List<Advice> out = new ArrayList<>();
        for (Weakness w : Weakness.values()) {
            int games = 0;
            int points = 0;
            for (CoachProfile.Entry e : now) {
                int n = e.weaknesses().getOrDefault(w, 0);
                points += n;
                games += n > 0 ? 1 : 0;
            }
            if (points == 0) {
                continue;
            }
            Trend trend = Trend.NEW;
            if (earlier.size() >= 4) {
                double before = earlier.stream().mapToInt(e -> e.weaknesses().getOrDefault(w, 0)).sum() / (double) earlier.size();
                double current = points / (double) now.size();
                trend = current < before * 0.75 ? Trend.IMPROVING : current > before * 1.3 + 0.1 ? Trend.WORSE : Trend.STEADY;
            }
            String text = w.statement() + " It happened in " + games + " of your last " + now.size() + (now.size() == 1 ? " game." : " games.");
            text += switch (trend) {
                case IMPROVING -> " You are improving: it used to happen more often.";
                case WORSE -> " It has become more frequent lately.";
                default -> "";
            };
            out.add(new Advice(w, games, points, trend, text));
        }
        out.sort((a, b) -> b.points() != a.points() ? b.points() - a.points() : b.games() - a.games());
        return out;
    }

    /** One or two sentences that sum up the player's current state. */
    public static String summary(CoachProfile profile) {
        List<CoachProfile.Entry> now = recent(profile, 0, RECENT);
        if (now.isEmpty()) {
            return "Review a game and I will start learning how you play.";
        }
        double accuracy = now.stream().mapToDouble(CoachProfile.Entry::accuracy).average().orElse(0);
        StringBuilder sb = new StringBuilder(String.format(java.util.Locale.ROOT, "Your average accuracy over the last %s is %.1f%%.",
                now.size() == 1 ? "game" : now.size() + " games", accuracy));
        List<CoachProfile.Entry> earlier = recent(profile, RECENT, RECENT);
        if (earlier.size() >= 4) {
            double before = earlier.stream().mapToDouble(CoachProfile.Entry::accuracy).average().orElse(0);
            double diff = accuracy - before;
            sb.append(Math.abs(diff) < 1 ? " That is stable compared with before." : String.format(java.util.Locale.ROOT, " That is %.1f points %s than before.", Math.abs(diff), diff > 0 ? "better" : "worse"));
        }
        List<Advice> advice = advice(profile);
        if (!advice.isEmpty()) {
            sb.append(" Focus on this first: ").append(advice.get(0).weakness().title().toLowerCase(java.util.Locale.ROOT)).append('.');
        }
        return sb.toString();
    }

    /** Average accuracy per phase over the recent games; phases never reached are absent. */
    public static Map<GamePhase, Double> phases(CoachProfile profile) {
        Map<GamePhase, Double> out = new EnumMap<>(GamePhase.class);
        for (GamePhase phase : GamePhase.values()) {
            recent(profile, 0, 30).stream().filter(e -> e.phases().containsKey(phase)).mapToDouble(e -> e.phases().get(phase))
                    .average().ifPresent(v -> out.put(phase, v));
        }
        return out;
    }

    /** Tactical motifs by number of times they were allowed (index 0) or missed (index 1), most frequent first. */
    public static Map<Tactics.Motif, int[]> motifs(CoachProfile profile) {
        Map<Tactics.Motif, int[]> counts = new EnumMap<>(Tactics.Motif.class);
        for (CoachProfile.Entry e : recent(profile, 0, 40)) {
            e.allowed().forEach((m, n) -> counts.computeIfAbsent(m, k -> new int[2])[0] += n);
            e.missed().forEach((m, n) -> counts.computeIfAbsent(m, k -> new int[2])[1] += n);
        }
        Map<Tactics.Motif, int[]> sorted = new LinkedHashMap<>();
        counts.entrySet().stream().sorted((a, b) -> b.getValue()[0] + b.getValue()[1] - a.getValue()[0] - a.getValue()[1])
                .forEach(e -> sorted.put(e.getKey(), e.getValue()));
        return sorted;
    }

    public static List<Group> openings(CoachProfile profile, int side) {
        return group(profile.games().stream().filter(e -> side < 0 || e.side() == side).toList(), CoachProfile.Entry::opening);
    }

    public static List<Group> opponents(CoachProfile profile) {
        return group(profile.games(), CoachProfile.Entry::opponent);
    }

    /** Results against rating bands of 200 points; unrated opponents are left out. */
    public static List<Group> ratingBands(CoachProfile profile) {
        List<Group> bands = group(profile.games().stream().filter(e -> e.opponentRating() > 0).toList(),
                e -> String.format(java.util.Locale.ROOT, "%d-%d", e.opponentRating() / 200 * 200, e.opponentRating() / 200 * 200 + 199));
        bands.sort((a, b) -> Integer.parseInt(a.name().split("-")[0]) - Integer.parseInt(b.name().split("-")[0]));
        return bands;
    }

    private static List<Group> group(List<CoachProfile.Entry> games, java.util.function.Function<CoachProfile.Entry, String> key) {
        Map<String, List<CoachProfile.Entry>> map = new LinkedHashMap<>();
        for (CoachProfile.Entry e : games) {
            map.computeIfAbsent(key.apply(e), k -> new ArrayList<>()).add(e);
        }
        List<Group> out = new ArrayList<>();
        map.forEach((name, list) -> out.add(new Group(name, list.size(), (int) list.stream().filter(e -> e.outcome() > 0).count(),
                (int) list.stream().filter(e -> e.outcome() == 0).count(), (int) list.stream().filter(e -> e.outcome() < 0).count(),
                list.stream().mapToDouble(CoachProfile.Entry::accuracy).average().orElse(0))));
        out.sort((a, b) -> b.games() - a.games());
        return out;
    }

    /** Puzzle themes that train the player's biggest problems. */
    public static List<String> trainingThemes(CoachProfile profile) {
        List<String> out = new ArrayList<>();
        for (Advice a : advice(profile).stream().limit(3).toList()) {
            for (String theme : a.weakness().puzzleThemes()) {
                if (!out.contains(theme)) {
                    out.add(theme);
                }
            }
        }
        return out;
    }
}
