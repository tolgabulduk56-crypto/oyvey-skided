package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.library.GameFilter;
import dev.ultimatechess.core.library.GameRecord;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Table of stored games. */
public final class GameList {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH).withZone(ZoneId.systemDefault());
    private static final float ROW = 46;

    private final Ui.Scroll scroll = new Ui.Scroll();
    private GameFilter filter;
    private List<GameRecord> games;
    private int revision = -1;

    public static String date(long time) {
        return DATE.format(Instant.ofEpochMilli(time));
    }

    /** Forgets the cached result after games were added or changed. */
    public void refresh() {
        games = null;
    }

    public List<GameRecord> games(GameFilter f) {
        if (games == null || !f.equals(filter) || revision != Chess.library().revision()) {
            if (!f.equals(filter)) {
                scroll.offset = 0;
            }
            filter = f;
            revision = Chess.library().revision();
            games = Chess.library().find(f);
        }
        return games;
    }

    /** @return the game that was clicked, or null */
    public GameRecord render(Ui ui, Rect r, List<GameRecord> list) {
        Canvas c = ui.c;
        GameRecord clicked = null;
        ui.beginScroll(scroll, r, list.size() * (ROW + 6));
        for (int i = 0; i < list.size(); i++) {
            Rect row = new Rect(r.x(), r.y() + i * (ROW + 6), r.w() - 12, ROW);
            if (!c.isVisible(row.x(), row.y(), row.w(), row.h())) {
                continue;
            }
            if (row(ui, row, list.get(i))) {
                clicked = list.get(i);
            }
        }
        ui.endScroll(scroll, r);
        return clicked;
    }

    public static boolean row(Ui ui, Rect row, GameRecord g) {
        Canvas c = ui.c;
        boolean clicked = ui.card(row, false, "game" + g.id());
        int color = g.result() == GameResult.DRAW ? Charts.DRAW : g.playerSide() < 0 || !g.result().isDecided() ? Theme.FAINT : g.outcome() > 0 ? Charts.WIN : Charts.LOSS;
        String result = !g.result().isDecided() ? "–" : g.result() == GameResult.DRAW ? "½" : g.playerSide() < 0 ? g.result().pgn() : g.outcome() > 0 ? "W" : "L";
        float box = 34;
        c.round(row.x() + 10, row.cy() - 13, box, 26, 6, Colors.alpha(color, 0.2f));
        c.label(result, row.x() + 10, row.cy() - 13, box, 26, TextStyle.STRONG, Colors.mix(color, Theme.TEXT, 0.35f), Align.CENTER);
        float x = row.x() + 56;
        float w = row.w() * 0.42f;
        c.label(player(g, 0) + "  –  " + player(g, 1), x, row.y() + 5, w, 19, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
        c.label(g.opening().isEmpty() ? (g.plies() + 1) / 2 + " moves" : g.opening(), x, row.y() + 24, w, 17, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        x += w + 12;
        c.icon(TimeControlPicker.icon(g.category()), x + 7, row.cy(), 14, TimeControlPicker.color(g.category()));
        c.label(g.control().isUnlimited() ? "No clock" : g.control().label(), x + 20, row.y(), 62, row.h(), TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        c.label(g.source().label() + (g.ratingDiff() == 0 ? "" : String.format(Locale.ROOT, "  %+d", g.ratingDiff())), x + 86, row.y(), 110, row.h(), TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        double progress = Chess.reviews().progress(g.id());
        Rect right = new Rect(row.right() - 230, row.y(), 218, row.h());
        if (progress >= 0) {
            ui.progress(new Rect(right.x(), right.cy() - 3, 76, 6), (float) progress, Theme.ACCENT);
        } else if (g.accuracy() != null) {
            String a = g.playerSide() >= 0 ? String.format(Locale.ROOT, "%.1f %%", g.accuracy()[g.playerSide()]) : String.format(Locale.ROOT, "%.0f / %.0f", g.accuracy()[0], g.accuracy()[1]);
            c.icon("target", right.x() + 7, right.cy(), 14, Theme.ACCENT);
            c.label(a, right.x() + 20, right.y(), 70, right.h(), TextStyle.SMALL_STRONG, Theme.TEXT, Align.LEFT);
        }
        c.label(date(g.time()), right.x() + 80, right.y(), right.w() - 80, right.h(), TextStyle.SMALL, Theme.FAINT, Align.RIGHT);
        return clicked;
    }

    private static String player(GameRecord g, int side) {
        return g.name(side) + (g.rating(side) > 0 ? " (" + g.rating(side) + ")" : "");
    }
}
