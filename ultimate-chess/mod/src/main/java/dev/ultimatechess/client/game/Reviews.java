package dev.ultimatechess.client.game;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Toasts;
import dev.ultimatechess.client.ui.pages.ReviewPage;
import dev.ultimatechess.core.analysis.GameAnalyzer;
import dev.ultimatechess.core.analysis.GameReport;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.coach.Exercise;
import dev.ultimatechess.core.engine.EngineService;
import dev.ultimatechess.core.library.GameRecord;
import java.io.IOException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Stores games, analyses them in the background and passes the results on to the coach. */
public final class Reviews {
    private static final class Task {
        GameRecord record;
        EngineService.Job<GameReport> job;
        volatile double progress;
        String error;
    }

    private final Map<String, Task> tasks = new LinkedHashMap<>();
    private final Map<String, GameReport> reports = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, GameReport> eldest) {
            return size() > 12;
        }
    };

    public void add(GameRecord r, boolean analyse) {
        try {
            Chess.library().save(r);
        } catch (IOException e) {
            Chess.LOG.error("Cannot save the game", e);
            Toasts.show("triangle-alert", "Game not saved", String.valueOf(e.getMessage()), Theme.RED);
        }
        if (analyse) {
            request(r);
        }
    }

    /** Starts the analysis of a game unless it is already running. */
    public void request(GameRecord r) {
        Task old = tasks.get(r.id());
        if (old != null && old.error == null) {
            return;
        }
        Task t = new Task();
        t.record = r;
        ChessGame game = r.toGame();
        GameAnalyzer.Quality quality = Chess.settings().quality;
        t.job = Chess.analysis().submit(engine -> GameAnalyzer.analyze(game, engine, quality, p -> t.progress = p, () -> t.job != null && t.job.isCancelled()));
        tasks.put(r.id(), t);
        t.job.future().whenComplete((report, error) -> Chess.onClient(() -> done(t, report, error)));
    }

    private void done(Task t, GameReport report, Throwable error) {
        if (t.job.isCancelled()) {
            tasks.remove(t.record.id());
            return;
        }
        if (error != null || report == null) {
            t.error = error == null ? "No result" : error.getMessage();
            Chess.LOG.error("Analysis failed", error);
            Toasts.show("triangle-alert", "Analysis failed", "The engine stopped unexpectedly. Please try again.", Theme.RED);
            return;
        }
        String id = t.record.id();
        tasks.remove(id);
        reports.put(id, report);
        GameRecord r = Chess.library().get(id);
        if (r == null) {
            return;
        }
        r = r.withAccuracy(report.white().accuracy(), report.black().accuracy());
        try {
            Chess.library().saveReport(id, report);
            Chess.library().save(r);
        } catch (IOException e) {
            Chess.LOG.error("Cannot save the analysis", e);
        }
        if (r.playerSide() >= 0) {
            if (!Chess.coach().contains(id)) {
                List<Exercise> exercises = Chess.coach().learn(r, r.toGame(), report, Chess.settings().coachLevel);
                for (Exercise e : exercises) {
                    Chess.puzzles().addOwn(id, r.opponent(), e, LocalDate.now());
                }
                Chess.saveCoach();
                Chess.savePuzzles();
            }
        }
        if (!((ReviewPage) Section.REVIEW.page()).isShowing(id)) {
            Toasts.show("scan-search", "Game Review ready", r.playerSide() < 0 ? r.white() + " – " + r.black()
                    : String.format(Locale.ROOT, "Your accuracy against %s: %.1f %%", r.opponent(), report.side(r.playerSide()).accuracy()), Theme.ACCENT);
        }
    }

    public void cancel(String id) {
        Task t = tasks.get(id);
        if (t != null) {
            t.job.cancel();
            tasks.remove(id);
        }
    }

    /** Between 0 and 1, or -1 when no analysis of this game is running. */
    public double progress(String id) {
        Task t = tasks.get(id);
        return t == null || t.error != null ? -1 : t.progress;
    }

    public String error(String id) {
        Task t = tasks.get(id);
        return t == null ? null : t.error;
    }

    public boolean isBusy() {
        return tasks.values().stream().anyMatch(t -> t.error == null);
    }

    /** The finished report, or null. */
    public GameReport report(String id) {
        GameReport r = reports.get(id);
        if (r == null && Chess.library().hasReport(id)) {
            r = Chess.library().loadReport(id);
            if (r != null) {
                reports.put(id, r);
            }
        }
        return r;
    }
}
