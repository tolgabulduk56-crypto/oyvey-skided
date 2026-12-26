package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.online.Online;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.Page;
import dev.ultimatechess.client.ui.ProfileView;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.ui.TextField;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.core.chess.RatingCategory;
import dev.ultimatechess.core.protocol.ServerMessage;
import java.util.List;

/** Best ranked players of the connected server, one list per time control category. */
public final class LeaderboardPage extends Page {
    private static final float ROW = 40;

    private final ProfileView profile = new ProfileView();
    private final TextField search = new TextField(18);
    private final Ui.Scroll scroll = new Ui.Scroll();
    private RatingCategory category = RatingCategory.BLITZ;
    private long refreshed;

    @Override
    public void opened() {
        refreshed = 0;
        Online o = Chess.online();
        if (o.isOnline() && !o.isGuest()) {
            o.openProfile(o.name());
        }
    }

    @Override
    public void render(Ui ui, Rect area) {
        Online online = Chess.online();
        if (!online.isOnline()) {
            ui.title(area, "Leaderboards", "The best ranked players of a chess server.");
            ui.empty(area.below(60).top(320), "trophy", "Not connected", "Ratings and leaderboards live on a chess server, so that everybody sees the same numbers. Connect to one first.");
            if (ui.button(new Rect(area.cx() - 100, area.y() + 390, 200, 40), "Go to Online", "globe", Ui.Kind.PRIMARY)) {
                ChessScreen.show(Section.ONLINE);
            }
            return;
        }
        if (System.currentTimeMillis() - refreshed > 20_000) {
            refreshed = System.currentTimeMillis();
            online.refreshLeaderboard(category);
        }
        ui.title(area, "Leaderboards", "Ranked games on " + online.serverName() + ". Friendly games never count.");
        Rect find = new Rect(area.right() - 260, area.y(), 260, 36);
        ui.textField(search, find, "Find a player", "search");
        if (search.submitted() && !search.text().isBlank()) {
            online.openProfile(search.text().trim());
        }
        String[] names = new String[RatingCategory.values().length];
        for (int i = 0; i < names.length; i++) {
            names[i] = RatingCategory.values()[i].label();
        }
        RatingCategory now = RatingCategory.values()[ui.tabs(area.below(62).top(38), category.ordinal(), names)];
        if (now != category) {
            category = now;
            scroll.offset = 0;
            online.refreshLeaderboard(now);
        }
        Rect body = area.below(114);
        list(ui, body.left(body.w() * 0.52f - 9), online);
        if (online.profileName() == null) {
            Rect r = body.right(body.w() * 0.48f - 9);
            ui.panel(r);
            ui.empty(r, "user", "Player profile", "Click a name to see ratings, history and games.");
        } else {
            profile.render(ui, body.right(body.w() * 0.48f - 9));
        }
    }

    private void list(Ui ui, Rect r, Online online) {
        Canvas c = ui.c;
        ui.panel(r);
        Rect in = r.inset(14, 12);
        ServerMessage.Leaderboard board = online.leaderboard(category);
        if (board == null) {
            ui.spinner(in.cx(), in.cy(), 14, Theme.ACCENT);
            return;
        }
        c.label("#", in.x(), in.y(), 40, 18, TextStyle.CAPTION, Theme.FAINT, Align.CENTER);
        c.label("Player", in.x() + 52, in.y(), 200, 18, TextStyle.CAPTION, Theme.FAINT, Align.LEFT);
        List<ServerMessage.Rank> top = board.top() == null ? List.of() : board.top();
        Rect foot = in.bottom(44);
        Rect view = in.below(24).above(52);
        float width = view.w() - (top.size() * ROW > view.h() ? 12 : 0); // room for the scroll bar
        c.label("Games", in.x() + width - 156, in.y(), 70, 18, TextStyle.CAPTION, Theme.FAINT, Align.RIGHT);
        c.label("Rating", in.x() + width - 94, in.y(), 80, 18, TextStyle.CAPTION, Theme.FAINT, Align.RIGHT);
        if (top.isEmpty()) {
            ui.empty(view, "trophy", "Still empty", "Players appear here after five ranked " + category.label() + " games, once their rating is reliable.");
        }
        ui.beginScroll(scroll, view, top.size() * ROW);
        for (int i = 0; i < top.size(); i++) {
            Rect row = new Rect(view.x(), view.y() + i * ROW, width, ROW - 4);
            if (c.isVisible(row.x(), row.y(), row.w(), row.h())) {
                rank(ui, row, top.get(i), online);
            }
        }
        ui.endScroll(scroll, view);
        c.separator(in.x(), foot.y() - 4, in.w(), Theme.BORDER);
        ServerMessage.Rank you = board.you();
        if (online.isGuest()) {
            c.label("Guests have no rating.", foot.x(), foot.y(), foot.w(), foot.h(), TextStyle.SMALL, Theme.FAINT, Align.CENTER);
        } else if (you == null) {
            c.label("Play at least five ranked " + category.label() + " games to get a place.", foot.x(), foot.y(), foot.w(), foot.h(), TextStyle.SMALL, Theme.FAINT, Align.CENTER);
        } else {
            rank(ui, foot.below(4).left(width), you, online);
        }
    }

    private static void rank(Ui ui, Rect r, ServerMessage.Rank k, Online online) {
        Canvas c = ui.c;
        boolean me = k.name().equals(online.name());
        boolean clicked = ui.card(r, k.name().equalsIgnoreCase(online.profileName()), "rank" + k.name() + r.y());
        int medal = switch (k.place()) {
            case 1 -> 0xFFE8B84A;
            case 2 -> 0xFFB9C0CC;
            case 3 -> 0xFFC98A5A;
            default -> 0;
        };
        if (medal != 0) {
            c.circle(r.x() + 20, r.cy(), 12, Colors.alpha(medal, 0.25f));
        }
        c.label(String.valueOf(k.place()), r.x(), r.y(), 40, r.h(), TextStyle.STRONG, medal != 0 ? medal : Theme.MUTED, Align.CENTER);
        c.label(k.name() + (me ? "  (you)" : ""), r.x() + 52, r.y(), r.w() - 220, r.h(), TextStyle.STRONG, me ? Theme.ACCENT : Theme.TEXT, Align.LEFT);
        c.label(String.valueOf(k.games()), r.right() - 156, r.y(), 70, r.h(), TextStyle.SMALL, Theme.MUTED, Align.RIGHT);
        c.label(String.valueOf(k.rating()), r.right() - 80, r.y(), 80 - 14, r.h(), TextStyle.HEADING, Theme.TEXT, Align.RIGHT);
        if (clicked) {
            online.openProfile(k.name());
        }
    }
}
