package dev.ultimatechess.core.coach;

import dev.ultimatechess.core.analysis.GamePhase;
import dev.ultimatechess.core.analysis.GameReport;
import dev.ultimatechess.core.analysis.MoveClass;
import dev.ultimatechess.core.analysis.MoveReview;
import dev.ultimatechess.core.analysis.SideSummary;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.RatingCategory;
import dev.ultimatechess.core.library.GameRecord;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** What the coach remembers about the player: one compact entry per reviewed game, saved as JSON. */
public final class CoachProfile {
    private static final int MAX_GAMES = 1000;
    private static final int MAX_EXERCISES = 4;

    /**
     * Lessons from one game.
     *
     * @param outcome    1 win, 0 draw, -1 loss
     * @param weaknesses number of mistakes per habit; serious mistakes count double
     * @param allowed    tactical motifs the player ran into
     * @param missed     tactical motifs the player overlooked
     */
    public record Entry(String gameId, long time, RatingCategory category, String opponent, int opponentRating, int outcome,
                        int side, String opening, double accuracy, int acpl, Map<GamePhase, Double> phases,
                        Map<Weakness, Integer> weaknesses, Map<Tactics.Motif, Integer> allowed, Map<Tactics.Motif, Integer> missed,
                        int inaccuracies, int mistakes, int misses, int blunders, int missedTactics, int moves, int performance) {
    }

    private final List<Entry> games = new ArrayList<>();

    /** Oldest first. */
    public List<Entry> games() {
        return games;
    }

    public boolean contains(String gameId) {
        return games.stream().anyMatch(e -> e.gameId().equals(gameId));
    }

    /**
     * Learns from a reviewed game and returns exercises made from its mistakes. Analysing the same
     * game again replaces the earlier entry.
     */
    public List<Exercise> learn(GameRecord record, ChessGame game, GameReport report, CoachLevel level) {
        int side = record.playerSide();
        if (side < 0 || report.moves().isEmpty()) {
            return List.of();
        }
        Map<Weakness, Integer> weaknesses = new EnumMap<>(Weakness.class);
        Map<Tactics.Motif, Integer> allowed = new EnumMap<>(Tactics.Motif.class);
        Map<Tactics.Motif, Integer> missed = new EnumMap<>(Tactics.Motif.class);
        List<MoveReview> instructive = new ArrayList<>();
        for (MoveReview r : report.moves()) {
            if (r.side() != side || !r.type().isError()) {
                continue;
            }
            Position before = game.positionAt(r.ply());
            MoveExplainer.Diagnosis d = MoveExplainer.diagnose(before, r, level);
            weaknesses.merge(d.weakness(), r.type().isSerious() ? 2 : 1, Integer::sum);
            if (d.motif() != null) {
                boolean own = d.weakness() == Weakness.MISSED_TACTICS || d.weakness() == Weakness.MISSED_MATE;
                (own ? missed : allowed).merge(d.motif(), 1, Integer::sum);
            }
            if (r.type().isSerious()) {
                instructive.add(r);
            }
        }
        if (record.reason() == EndReason.TIMEOUT && record.outcome() < 0 || usedTooMuchTime(game, side, record)) {
            weaknesses.merge(Weakness.TIME_MANAGEMENT, record.outcome() < 0 && record.reason() == EndReason.TIMEOUT ? 3 : 1, Integer::sum);
        }
        SideSummary s = report.side(side);
        String opening = report.opening().isEmpty() ? "Other" : report.opening().split(":")[0];
        games.removeIf(e -> e.gameId().equals(record.id()));
        games.add(new Entry(record.id(), record.time(), record.category(), record.opponent(), record.rating(side ^ 1), record.outcome(), side,
                opening, s.accuracy(), s.averageCentipawnLoss(), s.phaseAccuracy(), weaknesses, allowed, missed, s.count(MoveClass.INACCURACY),
                s.count(MoveClass.MISTAKE), s.count(MoveClass.MISS), s.count(MoveClass.BLUNDER), s.missedTactics(), s.moves(), s.performance()));
        games.sort((a, b) -> Long.compare(a.time(), b.time()));
        while (games.size() > MAX_GAMES) {
            games.remove(0);
        }
        // A few good exercises are repeated more willingly than a pile of them.
        instructive.sort((a, b) -> Double.compare(b.winLoss(), a.winLoss()));
        return instructive.stream().limit(MAX_EXERCISES).map(r -> MoveExplainer.explain(game.positionAt(r.ply()), r, level).exercise()).toList();
    }

    /** Less than a tenth of the time left before move 25. */
    private static boolean usedTooMuchTime(ChessGame game, int side, GameRecord record) {
        long base = record.control().baseSeconds() * 1000L;
        if (base == 0) {
            return false;
        }
        int first = Position.fromFen(game.startFen()).sideToMove();
        for (int i = 0; i < Math.min(50, game.size()); i++) {
            long clock = game.plies().get(i).clockMillis();
            if ((i + first) % 2 == side && clock >= 0 && clock < base / 10) {
                return true;
            }
        }
        return false;
    }
}
