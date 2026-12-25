package dev.ultimatechess.core.puzzles;

import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.coach.Exercise;
import dev.ultimatechess.core.coach.Weakness;
import dev.ultimatechess.core.rating.Glicko2;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The player's puzzle rating, history and personal exercises; saved as JSON. */
public final class PuzzleProfile {
    private static final int MAX_HISTORY = 1500;
    private static final int MAX_OWN = 400;
    /** Days until a solved exercise from the player's own game comes back. */
    private static final int[] INTERVALS = {1, 3, 7, 21, 60};

    /** A finished puzzle. */
    public record Entry(String id, long time, boolean clean, int puzzleRating, int ratingAfter) {
    }

    /** Success per theme. */
    public static final class ThemeStat {
        public int attempts;
        public int solved;

        public double rate() {
            return attempts == 0 ? 0 : (double) solved / attempts;
        }
    }

    /** An exercise made from a mistake of the player, repeated at growing intervals. */
    public static final class OwnPuzzle {
        public String id;
        public String gameId;
        public String fen;
        public List<Integer> solution;
        public List<Integer> accepted;
        public Weakness weakness;
        public String prompt;
        public String opponent;
        public int stage;
        public long dueDay;
        public int attempts;
        public int solvedCount;

        public boolean isMastered() {
            return stage >= INTERVALS.length;
        }

        public Puzzle toPuzzle() {
            // Only the first moves are clear-cut; long engine lines would punish equally good choices.
            List<Integer> line = solution.size() > 3 ? solution.subList(0, 3) : solution.size() == 2 ? solution.subList(0, 1) : solution;
            return new Puzzle(id, fen, Move.NONE, List.copyOf(line), List.copyOf(accepted), 0, List.of("ownGame"), Puzzle.Origin.OWN_GAME, prompt);
        }
    }

    private Glicko2.Rating rating = new Glicko2.Rating(1200, 250, 0.06);
    private int highest = 1200;
    private int streak;
    private int bestStreak;
    private final List<Entry> history = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();
    private final Map<String, ThemeStat> themes = new LinkedHashMap<>();
    private final List<Long> dailySolved = new ArrayList<>();
    private final List<OwnPuzzle> own = new ArrayList<>();
    private final Map<String, Integer> drills = new LinkedHashMap<>();
    private final Map<String, Integer> openings = new LinkedHashMap<>();

    public Glicko2.Rating rating() {
        return rating;
    }

    public int highest() {
        return highest;
    }

    public int streak() {
        return streak;
    }

    public int bestStreak() {
        return bestStreak;
    }

    public List<Entry> history() {
        return history;
    }

    public int solvedCount() {
        return (int) history.stream().filter(Entry::clean).count();
    }

    public Map<String, ThemeStat> themes() {
        return themes;
    }

    public boolean hasSeen(String id) {
        return seen.contains(id);
    }

    /** Forgets which puzzles were shown, so that the collection can be played again. */
    public void resetSeen() {
        seen.clear();
    }

    /** Records a finished rated puzzle and returns the rating change. */
    public int record(Puzzle puzzle, boolean clean, long now) {
        seen.add(puzzle.id());
        int before = rating.rounded();
        if (puzzle.origin() == Puzzle.Origin.COLLECTION || puzzle.origin() == Puzzle.Origin.GENERATED) {
            rating = Glicko2.update(rating, new Glicko2.Rating(puzzle.rating(), 80, 0.06), clean ? 1 : 0);
            highest = Math.max(highest, rating.rounded());
            streak = clean ? streak + 1 : 0;
            bestStreak = Math.max(bestStreak, streak);
            history.add(new Entry(puzzle.id(), now, clean, puzzle.rating(), rating.rounded()));
            if (history.size() > MAX_HISTORY) {
                history.remove(0);
            }
        }
        for (String theme : puzzle.themes()) {
            ThemeStat stat = themes.computeIfAbsent(theme, k -> new ThemeStat());
            stat.attempts++;
            stat.solved += clean ? 1 : 0;
        }
        return rating.rounded() - before;
    }

    // --------------------------------------------------------------- daily

    public boolean isDailySolved(LocalDate day) {
        return dailySolved.contains(day.toEpochDay());
    }

    public void markDailySolved(LocalDate day) {
        if (!isDailySolved(day)) {
            dailySolved.add(day.toEpochDay());
        }
    }

    /** Consecutive days with a solved daily puzzle, up to today or yesterday. */
    public int dailyStreak(LocalDate today) {
        long day = today.toEpochDay();
        if (!dailySolved.contains(day)) {
            day--;
        }
        int n = 0;
        while (dailySolved.contains(day - n)) {
            n++;
        }
        return n;
    }

    // ------------------------------------------------------------ training

    /** Fewest moves needed for a finished drill, or 0 when it was not solved yet. */
    public int drillBest(String id) {
        return drills.getOrDefault(id, 0);
    }

    public void recordDrill(String id, int moves) {
        drills.merge(id, moves, Math::min);
    }

    public int drillsSolved() {
        return drills.size();
    }

    /** How often an opening was played through without a mistake. */
    public int openingRuns(String name) {
        return openings.getOrDefault(name, 0);
    }

    public void recordOpening(String name) {
        openings.merge(name, 1, Integer::sum);
    }

    // --------------------------------------------------------- own mistakes

    public List<OwnPuzzle> own() {
        return own;
    }

    /** Adds an exercise unless the same position is already known. */
    public void addOwn(String gameId, String opponent, Exercise e, LocalDate today) {
        String key = Position.fromFen(e.fen()).toEpd();
        for (OwnPuzzle o : own) {
            if (Position.fromFen(o.fen).toEpd().equals(key)) {
                return;
            }
        }
        OwnPuzzle o = new OwnPuzzle();
        o.id = "own-" + Long.toHexString(Position.fromFen(e.fen()).key());
        o.gameId = gameId;
        o.opponent = opponent;
        o.fen = e.fen();
        o.solution = new ArrayList<>(e.solution());
        o.accepted = new ArrayList<>(e.accepted());
        o.weakness = e.weakness();
        o.prompt = e.prompt();
        o.dueDay = today.toEpochDay();
        own.add(o);
        if (own.size() > MAX_OWN) {
            own.remove(own.stream().filter(OwnPuzzle::isMastered).findFirst().orElse(own.get(0)));
        }
    }

    public List<OwnPuzzle> due(LocalDate today) {
        List<OwnPuzzle> out = new ArrayList<>();
        for (OwnPuzzle o : own) {
            if (!o.isMastered() && o.dueDay <= today.toEpochDay()) {
                out.add(o);
            }
        }
        return out;
    }

    /** Moves an exercise to its next repetition, or back to the start after a mistake. */
    public void recordOwn(String id, boolean clean, LocalDate today) {
        for (OwnPuzzle o : own) {
            if (o.id.equals(id)) {
                o.attempts++;
                if (clean) {
                    o.solvedCount++;
                    o.dueDay = today.toEpochDay() + INTERVALS[Math.min(o.stage, INTERVALS.length - 1)];
                    o.stage++;
                } else {
                    o.stage = 0;
                    o.dueDay = today.toEpochDay();
                }
            }
        }
    }
}
