package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.online.Online;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.RatingCategory;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.protocol.ServerMessage;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Public profile of a player on the chess server: ratings, history and games. */
public final class ProfileView {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH).withZone(ZoneId.systemDefault());
    private static final float ROW = 42;

    private final Ui.Scroll scroll = new Ui.Scroll();
    private RatingCategory category = RatingCategory.BLITZ;
    private String shown;

    /** Draws the profile that was requested last. */
    public void render(Ui ui, Rect r) {
        Online online = Chess.online();
        ui.panel(r);
        Rect in = r.inset(18, 16);
        ServerMessage.Profile p = online.profile();
        if (online.isProfileMissing()) {
            ui.empty(in, "user", "No such player", "Nobody with the name " + online.profileName() + " has played ranked games on this server.");
            return;
        }
        if (p == null) {
            ui.spinner(in.cx(), in.cy(), 14, Theme.ACCENT);
            return;
        }
        if (!p.name().equals(shown)) {
            shown = p.name();
            scroll.offset = 0;
            // Start with the time control this player uses most.
            int most = -1;
            for (RatingCategory c : RatingCategory.values()) {
                ServerMessage.RatingInfo i = p.ratings().get(c);
                if (i != null && i.games() > most) {
                    most = i.games();
                    category = c;
                }
            }
        }
        Canvas c = ui.c;
        c.label(p.name(), in.x(), in.y(), in.w() - 60, 28, TextStyle.TITLE, Theme.TEXT, Align.LEFT);
        c.label("Member since " + DAY.format(Instant.ofEpochMilli(p.since())), in.x(), in.y() + 28, in.w(), 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        boolean wide = in.w() > 640;
        Rect left = wide ? in.below(60).left(in.w() * 0.56f - 12) : in.below(60).top(296);
        ratings(ui, left, p);
        games(ui, wide ? in.below(60).right(in.w() * 0.44f - 12) : in.below(372), p, online.history());
    }

    private void ratings(Ui ui, Rect r, ServerMessage.Profile p) {
        Canvas c = ui.c;
        RatingCategory[] all = RatingCategory.values();
        for (int i = 0; i < all.length; i++) {
            RatingCategory k = all[i];
            ServerMessage.RatingInfo info = p.ratings().get(k);
            Rect t = r.top(66).column(i, all.length, 8);
            boolean on = k == category;
            float hot = ui.animate("profile" + k, ui.hover(t), 18);
            c.round(t.x(), t.y(), t.w(), t.h(), 8, on ? Colors.mix(Theme.RAISED, Theme.ACCENT, 0.16f) : Colors.mix(0xFF16181E, Theme.RAISED, hot));
            if (on) {
                c.border(t.x(), t.y(), t.w(), t.h(), 8, 1.4f, Theme.ACCENT);
            }
            c.icon(TimeControlPicker.icon(k), t.x() + 16, t.y() + 18, 13, TimeControlPicker.color(k));
            c.label(k.label(), t.x() + 28, t.y() + 9, t.w() - 30, 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
            boolean played = info != null && info.games() > 0;
            c.label(played ? info.rating() + (info.provisional() ? "?" : "") : "–", t.x() + 10, t.y() + 30, t.w() - 14, 28, TextStyle.TITLE, played ? Theme.TEXT : Theme.FAINT, Align.LEFT);
            if (played && info.provisional()) {
                ui.tooltip(t, "Provisional: still uncertain by ±" + 2 * info.deviation() + " points. A few more ranked games make it exact.");
            }
            if (ui.click("profile" + k, t)) {
                category = k;
            }
        }
        ServerMessage.RatingInfo info = p.ratings().get(category);
        Rect body = r.below(82);
        if (info == null || info.games() == 0) {
            c.label("No ranked " + category.label() + " games yet.", body.x(), body.y() + 50, body.w(), 20, TextStyle.BODY, Theme.FAINT, Align.CENTER);
            return;
        }
        c.label("Highest " + info.highest() + "  ·  " + info.games() + (info.games() == 1 ? " ranked game" : " ranked games") + "  ·  ±" + 2 * info.deviation(), body.x(), body.y(), body.w(), 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        float bars = 52;
        Rect graph = new Rect(body.x(), body.y() + 22, body.w(), Math.min(260, body.h() - 22 - bars - 10));
        List<Integer> h = info.history();
        if (h != null && h.size() > 1) {
            Charts.line(ui, graph, h.stream().mapToDouble(Integer::doubleValue).toArray(), 100, 0, 4000, v -> String.valueOf(Math.round(v)),
                    i -> h.get(i) + (i == 0 ? "" : String.format(Locale.ROOT, " (%+d)", h.get(i) - h.get(i - 1))) + "\n" + (i == h.size() - 1 ? "latest game" : h.size() - 1 - i + " games ago"), h.size() + " games ago", "latest");
        } else {
            c.label("The graph starts with the second ranked game.", graph.x(), graph.y(), graph.w(), graph.h(), TextStyle.SMALL, Theme.FAINT, Align.CENTER);
        }
        Charts.results(ui, new Rect(body.x(), graph.bottom() + 10, body.w(), bars), info.wins(), info.draws(), info.losses());
    }

    private void games(Ui ui, Rect r, ServerMessage.Profile p, ServerMessage.History h) {
        Canvas c = ui.c;
        List<ServerMessage.HistoryEntry> list = h != null ? h.games() : p.recent() == null ? List.of() : p.recent();
        c.label("Games" + (h == null ? "" : " (" + h.total() + ")"), r.x(), r.y(), r.w(), 20, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
        Rect view = r.below(28);
        if (list.isEmpty()) {
            c.label("No finished games yet.", view.x(), view.y(), view.w(), 20, TextStyle.SMALL, Theme.FAINT, Align.LEFT);
            return;
        }
        boolean more = h != null && list.size() < h.total();
        ui.beginScroll(scroll, view, list.size() * ROW + (more ? 40 : 0));
        for (int i = 0; i < list.size(); i++) {
            Rect row = new Rect(view.x(), view.y() + i * ROW, view.w() - 12, ROW - 4);
            if (c.isVisible(row.x(), row.y(), row.w(), row.h())) {
                game(ui, row, p.name(), list.get(i));
            }
        }
        if (more && ui.button(new Rect(view.x(), view.y() + list.size() * ROW + 2, view.w() - 12, 32), "Load older games", "chevron-down", Ui.Kind.GHOST)) {
            Chess.online().moreHistory();
        }
        ui.endScroll(scroll, view);
    }

    private static void game(Ui ui, Rect r, String name, ServerMessage.HistoryEntry g) {
        Canvas c = ui.c;
        boolean clicked = ui.card(r, false, "history" + g.id());
        int side = g.white().equalsIgnoreCase(name) ? 0 : 1;
        double score = g.result() == GameResult.ABORTED ? -1 : g.result().scoreFor(side);
        int color = score < 0 ? Theme.FAINT : score == 1 ? Charts.WIN : score == 0 ? Charts.LOSS : Charts.DRAW;
        c.round(r.x() + 8, r.cy() - 11, 26, 22, 5, Colors.alpha(color, 0.2f));
        c.label(score < 0 ? "–" : score == 1 ? "W" : score == 0 ? "L" : "½", r.x() + 8, r.cy() - 11, 26, 22, TextStyle.SMALL_STRONG, Colors.mix(color, Theme.TEXT, 0.35f), Align.CENTER);
        int rating = side == 0 ? g.blackRating() : g.whiteRating();
        c.label("vs " + (side == 0 ? g.black() : g.white()) + (rating > 0 ? " (" + rating + ")" : ""), r.x() + 44, r.y() + 2, r.w() - 150, 18, TextStyle.SMALL_STRONG, Theme.TEXT, Align.LEFT);
        TimeControl tc = new TimeControl(g.base(), g.increment());
        c.label((g.ranked() ? "Ranked " : "Friendly ") + (tc.isUnlimited() ? "no clock" : tc.label()) + " · " + (g.plies() + 1) / 2 + " moves", r.x() + 44, r.y() + 19, r.w() - 150, 16, TextStyle.CAPTION, Theme.MUTED, Align.LEFT);
        c.label(GameList.date(g.time()), r.right() - 116, r.y(), 106, r.h(), TextStyle.CAPTION, Theme.FAINT, Align.RIGHT);
        if (clicked) {
            Chess.online().openGame(g.id());
        }
    }
}
