package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.ui.Charts;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.GameList;
import dev.ultimatechess.client.ui.Navigation;
import dev.ultimatechess.client.ui.Page;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.core.analysis.GamePhase;
import dev.ultimatechess.core.coach.CoachAdvisor;
import dev.ultimatechess.core.coach.CoachLevel;
import dev.ultimatechess.core.coach.CoachProfile;
import dev.ultimatechess.core.coach.Tactics;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/** What the coach has learned from the player's games, and what to do about it. */
public final class CoachPage extends Page {
    private final AskView ask = new AskView();
    private final Ui.Scroll left = new Ui.Scroll();
    private final Ui.Scroll right = new Ui.Scroll();
    private final Ui.Scroll progress = new Ui.Scroll();
    private int tab;
    private int seen = -1;
    private List<CoachAdvisor.Advice> advice = List.of();
    private Map<GamePhase, Double> phases = Map.of();
    private Map<Tactics.Motif, int[]> motifs = Map.of();
    private List<CoachAdvisor.Group> openings = List.of();
    private List<CoachAdvisor.Group> opponents = List.of();
    private List<CoachAdvisor.Group> bands = List.of();
    private String summary = "";

    /** Opens the analysis board with a position. */
    public void ask(String fen) {
        tab = 2;
        ask.show(fen);
    }

    @Override
    public void opened() {
        seen = -1;
    }

    private void refresh() {
        CoachProfile p = Chess.coach();
        if (seen == p.games().size()) {
            return;
        }
        seen = p.games().size();
        advice = CoachAdvisor.advice(p);
        phases = CoachAdvisor.phases(p);
        motifs = CoachAdvisor.motifs(p);
        openings = CoachAdvisor.openings(p, -1);
        opponents = CoachAdvisor.opponents(p);
        bands = CoachAdvisor.ratingBands(p);
        summary = CoachAdvisor.summary(p);
    }

    @Override
    public void render(Ui ui, Rect area) {
        refresh();
        int now = ui.tabs(area.top(30), tab, "Your coach", "Progress", "Ask about a position");
        if (now != tab && tab == 2) {
            ask.leave();
        }
        tab = now;
        Rect body = area.below(44);
        if (tab == 2) {
            ask.render(ui, body);
            return;
        }
        if (tab == 1) {
            progress(ui, body);
            return;
        }
        overview(ui, body);
    }

    // ------------------------------------------------------------ overview

    private void overview(Ui ui, Rect area) {
        Canvas c = ui.c;
        Rect l = area.left(Math.round(area.w() * 0.62f));
        Rect head = l.top(74);
        ui.panel(head);
        c.icon("graduation-cap", head.x() + 34, head.cy(), 30, Theme.ACCENT);
        List<String> lines = c.wrap(summary, TextStyle.BODY, head.w() - 86);
        float th = lines.size() * TextStyle.BODY.lineHeight();
        c.paragraph(summary, head.x() + 66, head.cy() - th / 2, head.w() - 86, TextStyle.BODY, Theme.TEXT);
        c.text("What to work on", l.x(), l.y() + 88, TextStyle.HEADING, Theme.TEXT);
        Rect view = l.below(116);
        if (advice.isEmpty()) {
            boolean none = seen == 0;
            ui.empty(view.top(260), none ? "scan-search" : "circle-check", none ? "No reviewed games yet" : "Nothing stands out", none ? "Play against an AI champion or a friend. The coach reviews the game and remembers what it learns about you, on this computer only."
                    : "Your last games show no recurring mistakes. Keep playing!");
            if (none && ui.button(new Rect(view.cx() - 90, view.y() + 236, 180, 36), "Play a game", "swords", Ui.Kind.PRIMARY)) {
                ChessScreen.show(Section.CHAMPIONS);
            }
        } else {
            float w = view.w() - 14;
            float h = 0;
            for (CoachAdvisor.Advice a : advice) {
                h += adviceHeight(c, a, w) + 10;
            }
            ui.beginScroll(left, view, h);
            float y = view.y();
            for (CoachAdvisor.Advice a : advice) {
                float ah = adviceHeight(c, a, w);
                Rect r = new Rect(view.x(), y, w, ah);
                y += ah + 10;
                if (c.isVisible(r.x(), r.y(), r.w(), r.h()) && advice(ui, r, a)) {
                    break;
                }
            }
            ui.endScroll(left, view);
        }
        side(ui, area.after(l.w() + 18));
    }

    private static float adviceHeight(Canvas c, CoachAdvisor.Advice a, float w) {
        return 44 + c.paragraphHeight(a.text(), TextStyle.BODY, w - 32) + 6 + c.paragraphHeight(a.weakness().advice(), TextStyle.BODY, w - 32) + 54;
    }

    private static boolean advice(Ui ui, Rect r, CoachAdvisor.Advice a) {
        Canvas c = ui.c;
        ui.panel(r);
        float x = r.x() + 16;
        float w = r.w() - 32;
        c.text(a.weakness().title(), x, r.y() + 12, TextStyle.HEADING, Theme.TEXT);
        String trend = switch (a.trend()) {
            case NEW -> null;
            case IMPROVING -> "IMPROVING";
            case STEADY -> "UNCHANGED";
            case WORSE -> "MORE OFTEN";
        };
        if (trend != null) {
            ui.badge(x + c.width(a.weakness().title(), TextStyle.HEADING) + 10, r.y() + 22, trend, a.trend() == CoachAdvisor.Trend.IMPROVING ? Theme.GREEN : a.trend() == CoachAdvisor.Trend.WORSE ? Theme.RED : Theme.MUTED);
        }
        float y = r.y() + 40;
        y += c.paragraph(a.text(), x, y, w, TextStyle.BODY, Theme.TEXT) + 6;
        c.paragraph(a.weakness().advice(), x, y, w, TextStyle.BODY, Theme.MUTED);
        Rect row = new Rect(x, r.bottom() - 44, w, 32);
        boolean themes = !a.weakness().puzzleThemes().isEmpty();
        if (themes && ui.button(row.left(230), "Train: " + a.weakness().trainingName(), "dumbbell", Ui.Kind.NORMAL)) {
            Navigation.train(new TreeSet<>(a.weakness().puzzleThemes()), a.weakness().title());
            return true;
        }
        return false;
    }

    private void side(Ui ui, Rect area) {
        Canvas c = ui.c;
        CoachLevel level = Chess.settings().coachLevel;
        LocalDate today = LocalDate.now();
        int due = Chess.puzzles().due(today).size();
        boolean daily = Chess.puzzles().isDailySolved(today);
        int shownMotifs = Math.min(6, motifs.size());
        float h = 134 + 18 + 160 + 18 + (phases.isEmpty() ? 0 : 130 + 18) + (shownMotifs == 0 ? 0 : 66 + shownMotifs * 24);
        ui.beginScroll(right, area, h);
        float w = area.w() - 12;
        Rect a = new Rect(area.x(), area.y(), w, 134);
        ui.panel(a);
        c.text("How should I explain?", a.x() + 16, a.y() + 14, TextStyle.STRONG, Theme.TEXT);
        CoachLevel[] all = CoachLevel.values();
        String[] names = {"Beginner", "Interm.", "Advanced", "Expert"};
        int pick = ui.segmented(new Rect(a.x() + 14, a.y() + 40, a.w() - 28, 34), level.ordinal(), names);
        if (pick != level.ordinal()) {
            Chess.settings().coachLevel = all[pick];
            Chess.saveSettings();
        }
        c.paragraph(level.description(), a.x() + 16, a.y() + 84, a.w() - 32, TextStyle.SMALL, Theme.MUTED);

        Rect b = new Rect(area.x(), a.bottom() + 18, w, 160);
        ui.panel(b);
        c.text("Today", b.x() + 16, b.y() + 14, TextStyle.STRONG, Theme.TEXT);
        if (task(ui, new Rect(b.x() + 10, b.y() + 38, b.w() - 20, 36), "rotate-ccw", due == 0 ? "No exercises due" : due + (due == 1 ? " exercise" : " exercises") + " from your games", due == 0)) {
            Navigation.puzzles(PuzzlePage.MISTAKES);
        }
        if (task(ui, new Rect(b.x() + 10, b.y() + 76, b.w() - 20, 36), "calendar", daily ? "Daily puzzle solved" : "Solve the daily puzzle", daily)) {
            Navigation.puzzles(PuzzlePage.DAILY);
        }
        if (task(ui, new Rect(b.x() + 10, b.y() + 114, b.w() - 20, 36), "swords", "Play a training game", false)) {
            ChessScreen.show(Section.CHAMPIONS);
        }
        float y = b.bottom() + 18;
        if (!phases.isEmpty()) {
            Rect p = new Rect(area.x(), y, w, 130);
            ui.panel(p);
            c.text("Accuracy by phase", p.x() + 16, p.y() + 14, TextStyle.STRONG, Theme.TEXT);
            List<Charts.Bar> bars = new ArrayList<>();
            phases.forEach((k, v) -> bars.add(new Charts.Bar(k.label(), v, String.format(Locale.ROOT, "%.1f", v), k.label() + ": " + String.format(Locale.ROOT, "%.1f %% in your last games", v))));
            Charts.bars(ui, new Rect(p.x() + 16, p.y() + 42, p.w() - 32, 78), bars, 100, 92);
            y += 148;
        }
        if (shownMotifs > 0) {
            Rect m = new Rect(area.x(), y, w, 56 + shownMotifs * 24);
            ui.panel(m);
            c.text("Tactics", m.x() + 16, m.y() + 12, TextStyle.STRONG, Theme.TEXT);
            c.label("allowed", m.right() - 146, m.y() + 12, 60, 18, TextStyle.SMALL, Theme.FAINT, Align.RIGHT);
            c.label("missed", m.right() - 76, m.y() + 12, 60, 18, TextStyle.SMALL, Theme.FAINT, Align.RIGHT);
            int i = 0;
            for (Map.Entry<Tactics.Motif, int[]> e : motifs.entrySet()) {
                if (i == shownMotifs) {
                    break;
                }
                float ry = m.y() + 38 + i++ * 24;
                String name = e.getKey().label();
                c.label(name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1), m.x() + 16, ry, m.w() - 160, 24, TextStyle.BODY, Theme.TEXT, Align.LEFT);
                ui.tooltip(new Rect(m.x(), ry, m.w(), 24), e.getKey().definition());
                c.label(String.valueOf(e.getValue()[0]), m.right() - 146, ry, 60, 24, TextStyle.STRONG, Theme.MUTED, Align.RIGHT);
                c.label(String.valueOf(e.getValue()[1]), m.right() - 76, ry, 60, 24, TextStyle.STRONG, Theme.MUTED, Align.RIGHT);
            }
        }
        ui.endScroll(right, area);
    }

    private static boolean task(Ui ui, Rect r, String icon, String text, boolean done) {
        Canvas c = ui.c;
        if (ui.hover(r)) {
            c.round(r.x(), r.y(), r.w(), r.h(), 7, Theme.RAISED);
        }
        c.icon(done ? "circle-check" : icon, r.x() + 18, r.cy(), 17, done ? Theme.GREEN : Theme.ACCENT);
        c.label(text, r.x() + 38, r.y(), r.w() - 60, r.h(), TextStyle.BODY, done ? Theme.MUTED : Theme.TEXT, Align.LEFT);
        c.icon("chevron-right", r.right() - 14, r.cy(), 15, Theme.FAINT);
        return ui.click("task" + text, r);
    }

    // ------------------------------------------------------------ progress

    private void progress(Ui ui, Rect area) {
        Canvas c = ui.c;
        List<CoachProfile.Entry> games = Chess.coach().games();
        if (games.isEmpty()) {
            ui.empty(area, "chart-column", "No reviewed games yet", "Your accuracy, mistakes and results over time appear here after the first game review.");
            return;
        }
        List<CoachProfile.Entry> last = games.subList(Math.max(0, games.size() - 100), games.size());
        float w = area.w() - 14;
        int rows = Math.max(Math.min(8, openings.size()), Math.min(8, Math.max(opponents.size(), 1)));
        float h = 76 + 16 + 226 + 16 + 226 + 16 + 60 + rows * 28 + (bands.isEmpty() ? 0 : 76 + bands.size() * 28);
        ui.beginScroll(progress, area, h);
        float y = area.y();
        double accuracy = last.stream().mapToDouble(CoachProfile.Entry::accuracy).average().orElse(0);
        double blunders = last.stream().mapToInt(CoachProfile.Entry::blunders).average().orElse(0);
        double misses = last.stream().mapToInt(CoachProfile.Entry::missedTactics).average().orElse(0);
        int best = games.stream().mapToInt(CoachProfile.Entry::performance).max().orElse(0);
        String[][] tiles = {{"Reviewed games", String.valueOf(games.size()), "all time"}, {"Average accuracy", String.format(Locale.ROOT, "%.1f %%", accuracy), last.size() + " latest games"},
                {"Blunders per game", String.format(Locale.ROOT, "%.1f", blunders), last.size() + " latest games"}, {"Missed tactics per game", String.format(Locale.ROOT, "%.1f", misses), last.size() + " latest games"},
                {"Best performance", best == 0 ? "–" : String.valueOf(best), "estimated rating"}};
        for (int i = 0; i < tiles.length; i++) {
            Charts.tile(ui, new Rect(area.x(), y, w, 76).column(i, tiles.length, 12), tiles[i][0], tiles[i][1], tiles[i][2]);
        }
        y += 92;
        Rect a = new Rect(area.x(), y, w, 226);
        ui.panel(a);
        c.text("Accuracy, game by game", a.x() + 16, a.y() + 12, TextStyle.STRONG, Theme.TEXT);
        Charts.line(ui, a.below(38).inset(12, 6), last.stream().mapToDouble(CoachProfile.Entry::accuracy).toArray(), 20, 0, 100, v -> String.valueOf(Math.round(v)),
                i -> String.format(Locale.ROOT, "%.1f %% against %s%n%s", last.get(i).accuracy(), last.get(i).opponent(), GameList.date(last.get(i).time())), GameList.date(last.get(0).time()), "latest");
        y += 242;
        Rect b = new Rect(area.x(), y, w, 226);
        ui.panel(b);
        c.text("Mistakes and blunders, game by game", b.x() + 16, b.y() + 12, TextStyle.STRONG, Theme.TEXT);
        Charts.line(ui, b.below(38).inset(12, 6), last.stream().mapToDouble(e -> e.mistakes() + e.blunders() + e.misses()).toArray(), 6, 0, 60, v -> String.valueOf(Math.round(v)),
                i -> last.get(i).mistakes() + " mistakes, " + last.get(i).blunders() + " blunders, " + last.get(i).misses() + " missed chances\nagainst " + last.get(i).opponent(), GameList.date(last.get(0).time()), "latest");
        y += 242;
        Rect tables = new Rect(area.x(), y, w, 52 + rows * 28);
        table(ui, tables.column(0, 2, 16), "Openings", openings, 8);
        table(ui, tables.column(1, 2, 16), "Opponents", opponents, 8);
        y = tables.bottom() + 16;
        if (!bands.isEmpty()) {
            table(ui, new Rect(area.x(), y, w, 52 + bands.size() * 28), "Results by the opponent's rating", bands, 20);
        }
        ui.endScroll(progress, area);
    }

    static void table(Ui ui, Rect r, String title, List<CoachAdvisor.Group> groups, int limit) {
        Canvas c = ui.c;
        ui.panel(r);
        c.text(title, r.x() + 16, r.y() + 12, TextStyle.STRONG, Theme.TEXT);
        String[] heads = {"Games", "Won", "Drawn", "Lost", "Accuracy"};
        float[] at = {-268, -216, -166, -116, -66};
        for (int i = 0; i < 5; i++) {
            c.label(heads[i], r.right() + at[i] - (i == 4 ? 4 : 0), r.y() + 14, 54, 16, TextStyle.CAPTION, Theme.FAINT, Align.RIGHT);
        }
        for (int k = 0; k < Math.min(limit, groups.size()); k++) {
            CoachAdvisor.Group g = groups.get(k);
            Rect row = new Rect(r.x() + 16, r.y() + 40 + k * 28, r.w() - 32, 28);
            c.label(g.name().isEmpty() ? "Other openings" : g.name(), row.x(), row.y(), row.w() - 262, row.h(), TextStyle.BODY, Theme.TEXT, Align.LEFT);
            String[] v = {String.valueOf(g.games()), String.valueOf(g.wins()), String.valueOf(g.draws()), String.valueOf(g.losses()), String.format(Locale.ROOT, "%.1f", g.accuracy())};
            for (int i = 0; i < 5; i++) {
                c.label(v[i], r.right() + at[i], row.y(), 50, row.h(), TextStyle.SMALL, i == 4 ? Theme.TEXT : Theme.MUTED, Align.RIGHT);
            }
        }
    }

}
