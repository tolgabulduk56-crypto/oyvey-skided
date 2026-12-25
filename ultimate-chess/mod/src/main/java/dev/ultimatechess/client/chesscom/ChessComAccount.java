package dev.ultimatechess.client.chesscom;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.sound.Sounds;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Toasts;
import dev.ultimatechess.core.chesscom.ChessComClient;
import dev.ultimatechess.core.library.GameRecord;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

/**
 * Public Chess.com data of one player: profile, ratings, finished games and Daily games in progress.
 * New data is only requested while somebody looks at it. Everything here runs on the client thread.
 */
public final class ChessComAccount {
    /** Time between two questions for news; an unchanged answer is only a few bytes long. */
    private static final long REFRESH = 120_000;
    private static final long RETRY = 30_000;

    private String user = "";
    /** Grows with every change of the player, so that late answers about another one are ignored. */
    private int generation;
    private int pending;
    private String problem;
    private long refreshed;
    private int revision;

    private ChessComClient.Player player;
    private List<ChessComClient.Stat> stats = List.of();
    private List<ChessComClient.OngoingGame> ongoing = List.of();
    private List<String> months = List.of();
    private List<GameRecord> latest;
    private String month = "";
    private List<GameRecord> games = List.of();

    private List<GameRecord> missing = List.of();
    private int missingRevision = -1;

    private final Deque<String> queue = new ArrayDeque<>();
    private boolean importing;
    private int imported;
    private int total;

    // --------------------------------------------------------------- state

    /** The chosen player in lower case; empty when there is none. */
    public String user() {
        return user;
    }

    /** The name as its owner writes it. */
    public String name() {
        return player == null ? user : player.username();
    }

    public ChessComClient.Player player() {
        return player;
    }

    public List<ChessComClient.Stat> stats() {
        return stats;
    }

    public List<ChessComClient.OngoingGame> ongoing() {
        return ongoing;
    }

    /** Months with games, newest first. */
    public List<String> months() {
        return months;
    }

    /** Finished games of the newest month, newest first. */
    public List<GameRecord> latest() {
        return latest == null ? List.of() : latest;
    }

    public String month() {
        return month;
    }

    /** Finished games of the selected month, newest first. */
    public List<GameRecord> games() {
        return games;
    }

    public String problem() {
        return problem;
    }

    public boolean isLoading() {
        return pending > 0;
    }

    /** Changes with every new list of games. */
    public int revision() {
        return revision;
    }

    // ------------------------------------------------------------- loading

    /** Chooses a player. Only public data is read, so no password is needed. */
    public void open(String name) {
        String clean;
        try {
            clean = ChessComClient.normalize(name);
        } catch (ChessComClient.ChessComException e) {
            problem = e.getMessage();
            return;
        }
        if (!clean.equals(user)) {
            clear();
            user = clean;
        }
        refresh();
    }

    /** Forgets the player; imported games stay in the library. */
    public void close() {
        clear();
        Chess.settings().chessComUser = "";
        Chess.saveSettings();
    }

    private void clear() {
        generation++;
        revision++;
        user = "";
        pending = 0;
        problem = null;
        player = null;
        stats = List.of();
        ongoing = List.of();
        months = List.of();
        latest = null;
        month = "";
        games = List.of();
        missingRevision = -1;
        queue.clear();
        importing = false;
    }

    /** Called while the page or a board with this data is visible. */
    public void watch() {
        if (user.isEmpty()) {
            if (problem == null && !Chess.settings().chessComUser.isBlank()) {
                open(Chess.settings().chessComUser);
            }
        } else if (pending == 0 && !importing && System.currentTimeMillis() - refreshed > (problem == null ? REFRESH : RETRY)) {
            refresh();
        }
    }

    public void refresh() {
        if (user.isEmpty() || pending > 0) {
            return;
        }
        refreshed = System.currentTimeMillis();
        problem = null;
        if (player != null) {
            load();
            return;
        }
        request(Chess.chessCom().player(user), p -> {
            player = p;
            if (!user.equals(Chess.settings().chessComUser)) {
                Chess.settings().chessComUser = user;
                Chess.saveSettings();
            }
            load();
        });
    }

    private void load() {
        ChessComClient api = Chess.chessCom();
        request(api.stats(user), s -> stats = s);
        request(api.ongoing(user), this::ongoing);
        request(api.archives(user), m -> {
            months = m;
            if (m.isEmpty()) {
                latest = List.of();
                return;
            }
            String newest = m.get(0);
            boolean follow = month.isEmpty() || latest != null && games == latest;
            request(api.games(user, newest), g -> {
                latest(g);
                if (follow && games != latest) {
                    month = newest;
                    show(latest);
                }
            });
        });
    }

    private <T> void request(CompletableFuture<T> answer, Consumer<T> then) {
        int asked = generation;
        pending++;
        answer.whenComplete((value, error) -> Chess.onClient(() -> {
            if (asked != generation) {
                return;
            }
            pending--;
            if (error == null) {
                then.accept(value);
            } else {
                Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
                problem = cause instanceof ChessComClient.ChessComException ? cause.getMessage() : "Chess.com cannot be reached right now.";
                importing = false;
                queue.clear();
            }
        }));
    }

    private void show(List<GameRecord> list) {
        games = list;
        missingRevision = -1;
        revision++;
    }

    private void latest(List<GameRecord> list) {
        Map<String, GameRecord> known = new HashMap<>();
        latest().forEach(g -> known.put(g.link(), g));
        List<GameRecord> fresh = new ArrayList<>();
        List<GameRecord> next = new ArrayList<>();
        for (GameRecord g : list) {
            GameRecord old = known.get(g.link());
            next.add(old == null ? g : old);
            if (old == null) {
                fresh.add(g);
            }
        }
        boolean first = latest == null;
        if (!first && fresh.isEmpty()) {
            return;
        }
        latest = next;
        revision++;
        missingRevision = -1;
        if (Chess.settings().chessComSync) {
            store(fresh);
        }
        if (!first) {
            GameRecord g = fresh.get(0);
            Toasts.show("monitor-play", fresh.size() == 1 ? "New Chess.com game" : fresh.size() + " new Chess.com games", g.white() + " – " + g.black() + "  " + g.result().pgn(), Theme.ACCENT);
            if (Chess.settings().chessComSync && Chess.settings().autoReview && fresh.size() < 4) {
                fresh.forEach(r -> Chess.reviews().request(r));
            }
        }
    }

    private void ongoing(List<ChessComClient.OngoingGame> list) {
        for (ChessComClient.OngoingGame g : list) {
            for (ChessComClient.OngoingGame old : ongoing) {
                boolean mine = (g.turn() == 0 ? g.white() : g.black()).equalsIgnoreCase(user);
                if (old.url().equals(g.url()) && old.turn() != g.turn() && mine) {
                    Sounds.NOTIFY.play();
                    Toasts.show("monitor-play", "Your turn on Chess.com", "Daily game against " + (g.turn() == 0 ? g.black() : g.white()) + ".", Theme.ACCENT);
                }
            }
        }
        if (!list.equals(ongoing)) {
            ongoing = List.copyOf(list);
            revision++;
        }
    }

    /** Shows the finished games of another month. */
    public void select(String wanted) {
        if (wanted.equals(month) || !months.contains(wanted)) {
            return;
        }
        month = wanted;
        if (wanted.equals(months.get(0)) && latest != null) {
            show(latest);
            return;
        }
        show(List.of());
        request(Chess.chessCom().games(user, wanted), g -> {
            if (wanted.equals(month)) {
                show(g);
            }
        });
    }

    // ----------------------------------------------------------- importing

    /** Games of the selected month that are not in the library yet. */
    public List<GameRecord> missing() {
        int now = Chess.library().revision();
        if (missingRevision != now) {
            missingRevision = now;
            missing = Chess.library().missing(games);
        }
        return missing;
    }

    private static int store(Collection<GameRecord> list) {
        try {
            return Chess.library().addAll(list).size();
        } catch (IOException e) {
            Chess.LOG.error("Cannot store Chess.com games", e);
            Toasts.show("triangle-alert", "Games not saved", String.valueOf(e.getMessage()), Theme.RED);
            return 0;
        }
    }

    /** Stores the newest games when the player wants that to happen automatically. */
    public void storeLatest() {
        if (Chess.settings().chessComSync) {
            store(latest());
        }
    }

    /** Copies the games of the selected month into the library. */
    public void importMonth() {
        told(store(games));
    }

    /** Copies the games of all months into the library, one month after the other. */
    public void importAll() {
        if (importing || months.isEmpty()) {
            return;
        }
        queue.clear();
        queue.addAll(months);
        total = months.size();
        imported = 0;
        importing = true;
        problem = null;
        next();
    }

    private void next() {
        String m = queue.poll();
        if (m == null) {
            importing = false;
            told(imported);
            return;
        }
        request(Chess.chessCom().games(user, m), g -> {
            imported += store(g);
            if (importing) {
                next();
            }
        });
    }

    public void stopImport() {
        if (importing) {
            importing = false;
            queue.clear();
            told(imported);
        }
    }

    public boolean isImporting() {
        return importing;
    }

    /** Part of the import that is done, 0 to 1. */
    public float importProgress() {
        return total == 0 ? 0 : (total - queue.size() - 1f) / total;
    }

    public int imported() {
        return imported;
    }

    private static void told(int n) {
        Toasts.show("download", n == 0 ? "Nothing new" : n == 1 ? "One game added" : n + " games added", n == 0 ? "All these games are in your library already." : "Find them in the Game Library.", Theme.ACCENT);
    }
}
