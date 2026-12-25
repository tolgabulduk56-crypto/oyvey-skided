package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.online.Online;
import dev.ultimatechess.client.ui.Charts;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.Page;
import dev.ultimatechess.client.ui.ProfileView;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.library.GameFilter;
import dev.ultimatechess.core.library.GameRecord;
import dev.ultimatechess.core.library.GameStats;
import dev.ultimatechess.core.puzzles.PuzzleProfile;
import dev.ultimatechess.core.puzzles.PuzzleThemes;
import dev.ultimatechess.core.training.Drill;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The player's results: all stored games, ranked ratings and puzzles. */
public final class StatisticsPage extends Page {
    private final ProfileView profile = new ProfileView();
    private final Ui.Scroll scroll = new Ui.Scroll();
    private int tab;
    private int source;
    private int revision = -1;
    private int seenSource;
    private GameStats stats;
    private boolean asked;

    @Override
    public void opened() {
        revision = -1;
        asked = false;
    }

    @Override
    public void render(Ui ui, Rect area) {
        ui.title(area, "Statistics", "Your results on this computer and on the chess server.");
        tab = ui.tabs(area.below(62).top(38), tab, "All games", "Ranked ratings", "Puzzles and training");
        Rect body = area.below(114);
        switch (tab) {
            case 0 -> games(ui, body);
            case 1 -> ranked(ui, body);
            default -> puzzles(ui, body);
        }
    }

    // -------------------------------------------------------------- games

    private void games(Ui ui, Rect area) {
        Canvas c = ui.c;
        List<String> names = new ArrayList<>(List.of("All sources"));
        for (GameRecord.Source s : GameRecord.Source.values()) {
            names.add(s.label());
        }
        if (stats == null || revision != Chess.library().revision() || seenSource != source) {
            revision = Chess.library().revision();
            seenSource = source;
            GameRecord.Source only = source == 0 ? null : GameRecord.Source.values()[source - 1];
            stats = GameStats.of(Chess.library().find(new GameFilter("", GameFilter.Outcome.ANY, null, only)));
        }
        ui.dropdown(new Rect(area.right() - 180, area.y() - 54, 180, 34), names, source, i -> source = i);
        GameStats s = stats;
        if (s.total().games() == 0) {
            ui.empty(area, "chart-column", "No games yet", "Every finished game against an AI champion, a friend or an online opponent counts here.");
            return;
        }
        float w = area.w() - 14;
        int opponents = Math.min(10, s.opponents().size());
        int groups = s.colors().size() + s.categories().size() + 1;
        float tables = Math.max(52 + opponents * 28, 52 + groups * 28);
        float ways = 52 + Math.max(s.won().size(), Math.max(s.lost().size(), 1)) * 26;
        ui.beginScroll(scroll, area, 76 + 16 + 100 + 16 + tables + 16 + ways);
        float y = area.y();
        String[][] tiles = {{"Games", String.valueOf(s.total().games()), String.format(Locale.ROOT, "%.0f moves on average", s.moves())}, {"Score", Math.round(100 * s.total().score()) + " %", "a draw counts half"},
                {"Current streak", s.streak() == 0 ? "–" : s.streak() > 0 ? s.streak() + (s.streak() == 1 ? " win" : " wins") : -s.streak() + (s.streak() == -1 ? " loss" : " losses"), "in a row"},
                {"Longest winning streak", String.valueOf(s.bestStreak()), "all time"}};
        for (int i = 0; i < tiles.length; i++) {
            Charts.tile(ui, new Rect(area.x(), y, w, 76).column(i, tiles.length, 12), tiles[i][0], tiles[i][1], tiles[i][2]);
        }
        y += 92;
        Rect bar = new Rect(area.x(), y, w, 100);
        ui.panel(bar);
        c.text("Results", bar.x() + 16, bar.y() + 12, TextStyle.STRONG, Theme.TEXT);
        Charts.results(ui, new Rect(bar.x() + 16, bar.y() + 38, bar.w() - 32, 50), s.total().wins(), s.total().draws(), s.total().losses());
        y += 116;
        Rect row = new Rect(area.x(), y, w, tables);
        List<GameStats.Group> kinds = new ArrayList<>(s.colors());
        kinds.add(null);
        kinds.addAll(s.categories());
        table(ui, row.column(0, 2, 16), "Colors and time controls", kinds);
        table(ui, row.column(1, 2, 16), "Opponents", s.opponents().subList(0, opponents));
        y += tables + 16;
        Rect end = new Rect(area.x(), y, w, ways);
        endings(ui, end.column(0, 2, 16), "How you win", s.won(), s.total().wins());
        endings(ui, end.column(1, 2, 16), "How you lose", s.lost(), s.total().losses());
        ui.endScroll(scroll, area);
    }

    /** Null entries become a separating line. */
    private static void table(Ui ui, Rect r, String title, List<GameStats.Group> groups) {
        Canvas c = ui.c;
        ui.panel(r);
        c.text(title, r.x() + 16, r.y() + 12, TextStyle.STRONG, Theme.TEXT);
        String[] heads = {"Games", "Won", "Drawn", "Lost", "Score"};
        for (int i = 0; i < 5; i++) {
            c.label(heads[i], r.right() - 266 + i * 50, r.y() + 14, 50, 16, TextStyle.CAPTION, Theme.FAINT, Align.RIGHT);
        }
        float y = r.y() + 40;
        for (GameStats.Group g : groups) {
            if (g == null) {
                c.separator(r.x() + 16, y + 6, r.w() - 32, Theme.BORDER);
                y += 14;
                continue;
            }
            c.label(g.name(), r.x() + 16, y, r.w() - 290, 28, TextStyle.BODY, Theme.TEXT, Align.LEFT);
            String[] v = {String.valueOf(g.games()), String.valueOf(g.wins()), String.valueOf(g.draws()), String.valueOf(g.losses()), Math.round(100 * g.score()) + " %"};
            for (int i = 0; i < 5; i++) {
                c.label(v[i], r.right() - 266 + i * 50, y, 50, 28, TextStyle.SMALL, i == 4 ? Theme.TEXT : Theme.MUTED, Align.RIGHT);
            }
            y += 28;
        }
    }

    private static void endings(Ui ui, Rect r, String title, Map<EndReason, Integer> ways, int total) {
        ui.panel(r);
        ui.c.text(title, r.x() + 16, r.y() + 12, TextStyle.STRONG, Theme.TEXT);
        if (ways.isEmpty()) {
            ui.c.label("Not yet.", r.x() + 16, r.y() + 40, r.w(), 20, TextStyle.SMALL, Theme.FAINT, Align.LEFT);
            return;
        }
        List<Charts.Bar> bars = new ArrayList<>();
        ways.entrySet().stream().sorted(Map.Entry.<EndReason, Integer>comparingByValue().reversed()).forEach(e -> {
            String name = e.getKey().text();
            bars.add(new Charts.Bar(name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1), e.getValue(), String.valueOf(e.getValue()), e.getValue() + " of " + total + " games"));
        });
        Charts.bars(ui, new Rect(r.x() + 16, r.y() + 40, r.w() - 32, r.h() - 46), bars, bars.getFirst().value(), 170);
    }

    // ------------------------------------------------------------- ranked

    private void ranked(Ui ui, Rect r) {
        Online online = Chess.online();
        if (!online.isOnline() || online.isGuest()) {
            asked = false;
            ui.empty(r.top(300), "trending-up", online.isOnline() ? "Guests have no rating" : "Not connected",
                    "Bullet, Blitz, Rapid and Classical ratings are kept by the chess server and only change in ranked games.");
            if (ui.button(new Rect(r.cx() - 100, r.y() + 290, 200, 40), "Go to Online", "globe", Ui.Kind.PRIMARY)) {
                ChessScreen.show(Section.ONLINE);
            }
            return;
        }
        if (!asked) {
            asked = true;
            online.openProfile(online.name());
        }
        profile.render(ui, r);
    }

    // ------------------------------------------------------------ puzzles

    private static void puzzles(Ui ui, Rect r) {
        Canvas c = ui.c;
        PuzzleProfile p = Chess.puzzles();
        int solved = p.solvedCount();
        String[][] tiles = {{"Puzzle rating", String.valueOf((int) Math.round(p.rating().rating())), "highest " + p.highest()}, {"Solved", solved + " of " + p.history().size(), p.history().isEmpty() ? "" : Math.round(100.0 * solved / p.history().size()) + " %"},
                {"Best streak", String.valueOf(p.bestStreak()), "now " + p.streak()}, {"Daily puzzle", p.dailyStreak(LocalDate.now()) + (p.dailyStreak(LocalDate.now()) == 1 ? " day" : " days"), "in a row"},
                {"Endgame drills", p.drillsSolved() + " of " + Drill.ALL.size(), "won"}};
        for (int i = 0; i < tiles.length; i++) {
            Charts.tile(ui, r.top(76).column(i, tiles.length, 12), tiles[i][0], tiles[i][1], tiles[i][2]);
        }
        Rect graph = r.below(92).top(270);
        ui.panel(graph);
        c.text("Puzzle rating", graph.x() + 16, graph.y() + 12, TextStyle.STRONG, Theme.TEXT);
        PuzzleView.history(ui, graph.below(38).inset(12, 6));
        Rect themes = r.below(378);
        List<Map.Entry<String, PuzzleProfile.ThemeStat>> all = p.themes().entrySet().stream().filter(e -> e.getValue().attempts >= 3).toList();
        half(ui, themes.column(0, 2, 16), "Your strongest themes", all, Comparator.comparingDouble((Map.Entry<String, PuzzleProfile.ThemeStat> e) -> -e.getValue().rate()));
        half(ui, themes.column(1, 2, 16), "Worth training", all, Comparator.comparingDouble(e -> e.getValue().rate()));
    }

    private static void half(Ui ui, Rect r, String title, List<Map.Entry<String, PuzzleProfile.ThemeStat>> all, Comparator<Map.Entry<String, PuzzleProfile.ThemeStat>> order) {
        ui.panel(r);
        ui.c.text(title, r.x() + 16, r.y() + 12, TextStyle.STRONG, Theme.TEXT);
        if (all.size() < 2) {
            ui.c.paragraph("Appears after a few puzzles of different themes.", r.x() + 16, r.y() + 40, r.w() - 32, TextStyle.SMALL, Theme.FAINT);
            return;
        }
        int rows = Math.min((int) ((r.h() - 48) / 26), 5);
        List<Charts.Bar> bars = all.stream().sorted(order).limit(rows).map(e -> new Charts.Bar(PuzzleThemes.name(e.getKey()), e.getValue().rate(), Math.round(100 * e.getValue().rate()) + " %",
                e.getValue().solved + " of " + e.getValue().attempts + " solved")).toList();
        Charts.bars(ui, new Rect(r.x() + 16, r.y() + 40, r.w() - 32, r.h() - 46), bars, 1, 170);
    }
}
