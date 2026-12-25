package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.Settings;
import dev.ultimatechess.client.chesscom.ChessComAccount;
import dev.ultimatechess.client.chesscom.ChessComSource;
import dev.ultimatechess.client.game.ReplaySource;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.ui.BoardView;
import dev.ultimatechess.client.ui.Charts;
import dev.ultimatechess.client.ui.GameList;
import dev.ultimatechess.client.ui.Navigation;
import dev.ultimatechess.client.ui.Page;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.TextField;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.TimeControlPicker;
import dev.ultimatechess.client.ui.Toasts;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.client.world.WorldBoard;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chesscom.ChessComClient;
import dev.ultimatechess.core.library.GameRecord;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

/** Public Chess.com data of a player: ratings, finished games to replay and import, Daily games in progress. */
public final class ChessComPage extends Page {
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH).withZone(ZoneId.systemDefault());
    private static final float ROW = 48;

    private final TextField name = new TextField(30);
    private final Ui.Scroll scroll = new Ui.Scroll();
    private boolean daily;
    private ReplaySource preview;
    private String dailyUrl;
    private ChessComClient.OngoingGame dailyShown;
    private ChessGame dailyGame;
    private long ticked;
    private String shownUser = "";

    @Override
    public void render(Ui ui, Rect area) {
        ChessComAccount a = Chess.account();
        a.watch();
        if (!a.user().equals(shownUser)) {
            shownUser = a.user();
            preview = null;
            dailyUrl = null;
            daily = false;
            scroll.offset = 0;
        }
        ui.title(area.before(420), "Chess.com", "Public games and ratings through the official Published Data API.");
        if (a.player() == null) {
            connect(ui, area.below(66), a);
            return;
        }
        Rect tools = new Rect(area.right() - 356, area.y(), 356, 36);
        ui.textField(name, tools.left(200), "Another username", "user");
        if (ui.button(new Rect(tools.x() + 208, tools.y(), 104, 36), "Show", "search", Ui.Kind.NORMAL, !name.text().isBlank()) || name.submitted()) {
            open(a);
            return;
        }
        if (a.isLoading()) {
            ui.spinner(tools.right() - 18, tools.cy(), 10, Theme.ACCENT);
        } else if (ui.iconButton(tools.right(36), "refresh-cw", "Ask for news now")) {
            a.refresh();
        }
        summary(ui, area.below(62).top(78), a);
        tabs(ui, area.below(152).top(34), a);
        Rect body = area.below(196);
        Rect side = body.right(356);
        Rect list = body.before(356 + 16);
        if (daily) {
            dailyGames(ui, list, a);
            dailyPreview(ui, side, a);
        } else {
            finished(ui, list, a);
            preview(ui, side, a);
        }
    }

    private void open(ChessComAccount a) {
        a.open(name.text());
        if (a.problem() == null) {
            name.set("");
        }
    }

    // --------------------------------------------------------- no player yet

    private void connect(Ui ui, Rect area, ChessComAccount a) {
        Canvas c = ui.c;
        Rect r = new Rect(area.cx() - 330, area.y() + 20, 660, 470);
        ui.panel(r);
        Rect in = r.inset(32, 28);
        c.icon("monitor-play", in.cx(), in.y() + 16, 36, Theme.ACCENT);
        c.label("Your Chess.com games in Minecraft", in.x(), in.y() + 46, in.w(), 28, TextStyle.TITLE, Theme.TEXT, Align.CENTER);
        c.label("Enter a username. Only public data is read, so no login and no password is needed.", in.x(), in.y() + 78, in.w(), 20, TextStyle.BODY, Theme.MUTED, Align.CENTER);
        Rect form = new Rect(in.x() + 60, in.y() + 114, in.w() - 120, 40);
        ui.textField(name, form.before(146), "Chess.com username", "user");
        boolean loading = a.isLoading();
        if ((ui.button(form.right(138), loading ? "Loading…" : "Show games", loading ? null : "arrow-right", Ui.Kind.PRIMARY, !loading && !name.text().isBlank()) || name.submitted()) && !loading) {
            open(a);
        }
        if (a.problem() != null) {
            c.label(a.problem(), in.x(), in.y() + 162, in.w(), 20, TextStyle.BODY, Theme.RED, Align.CENTER);
        }
        c.separator(in.x(), in.y() + 194, in.w(), Theme.BORDER);
        Rect lists = in.below(210);
        points(c, lists.column(0, 2, 24), "What you can do here", "check", Theme.GREEN, "See ratings and statistics", "Replay every finished game, here or on the Chess.com board", "Follow Daily games in progress", "Add games to your library for Game Review, coach and statistics");
        points(c, lists.column(1, 2, 24), "What Chess.com does not offer to other programs", "x", Theme.FAINT, "Playing moves on Chess.com from Minecraft", "Live games before they are finished");
        c.label("PGN files from any website can be added in the Game Library.", in.x(), in.bottom() - 16, in.w(), 18, TextStyle.SMALL, Theme.FAINT, Align.CENTER);
    }

    private static void points(Canvas c, Rect r, String title, String icon, int color, String... lines) {
        c.label(title, r.x(), r.y(), r.w(), 20, TextStyle.SMALL_STRONG, Theme.MUTED, Align.LEFT);
        float y = r.y() + 28;
        for (String line : lines) {
            c.icon(icon, r.x() + 7, y + 9, 14, color);
            y += c.paragraph(line, r.x() + 22, y, r.w() - 22, TextStyle.BODY, Theme.TEXT) + 8;
        }
    }

    // ------------------------------------------------------------- summary

    private void summary(Ui ui, Rect r, ChessComAccount a) {
        Canvas c = ui.c;
        ChessComClient.Player p = a.player();
        Rect card = r.left(236);
        ui.panel(card);
        float x = card.x() + 14;
        if (!p.title().isEmpty()) {
            float w = c.width(p.title(), TextStyle.SMALL_STRONG) + 12;
            c.round(x, card.y() + 13, w, 20, 5, 0xFF9B3B36);
            c.textCentered(p.title(), x + 6, card.y() + 23, TextStyle.SMALL_STRONG, 0xFFFFFFFF);
            x += w + 8;
        }
        c.label(p.username(), x, card.y() + 10, card.right() - x - 42, 26, TextStyle.HEADING.size(18), Theme.TEXT, Align.LEFT);
        c.label("Member since " + DAY.format(Instant.ofEpochSecond(p.joined())), card.x() + 14, card.y() + 42, card.w() - 24, 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        if (ui.iconButton(new Rect(card.right() - 38, card.y() + 8, 30, 30), "link", "Open the profile in your browser")) {
            browse(p.url());
        }
        List<ChessComClient.Stat> stats = a.stats();
        Rect rest = r.after(248);
        for (int i = 0; i < stats.size(); i++) {
            ChessComClient.Stat s = stats.get(i);
            Rect t = rest.column(i, Math.max(4, stats.size()), 10);
            String games = s.games() == 0 ? "" : String.format(Locale.ROOT, "%,d games", s.games());
            Charts.tile(ui, t, s.label(), s.current() == 0 ? "–" : String.valueOf(s.current()), s.games() == 0 ? s.label().equals("Puzzles") ? "highest rating" : "" : "best " + s.best());
            if (!games.isEmpty()) {
                ui.tooltip(t, games + ": " + s.wins() + " won, " + s.draws() + " drawn, " + s.losses() + " lost");
            }
        }
    }

    private void tabs(Ui ui, Rect r, ChessComAccount a) {
        int n = a.ongoing().size();
        int now = ui.tabs(r, daily ? 1 : 0, "Finished games", n == 0 ? "Daily games" : "Daily games (" + n + ")");
        if (now == 1 != daily) {
            daily = now == 1;
            scroll.offset = 0;
        }
        if (!daily && !a.months().isEmpty()) {
            List<String> names = a.months().stream().map(m -> MONTH.format(YearMonth.of(Integer.parseInt(m.substring(0, 4)), Integer.parseInt(m.substring(5))))).toList();
            ui.dropdown(new Rect(r.right() - 190, r.y() - 6, 190, 34), names, a.months().indexOf(a.month()), i -> {
                a.select(a.months().get(i));
                scroll.offset = 0;
            });
        }
    }

    // ------------------------------------------------------------ finished

    private void finished(Ui ui, Rect r, ChessComAccount a) {
        List<GameRecord> games = a.games();
        Rect view = r.top(r.h() - 48);
        if (games.isEmpty()) {
            if (a.isLoading()) {
                ui.spinner(view.cx(), view.cy(), 14, Theme.ACCENT);
            } else {
                ui.empty(view, a.problem() != null ? "wifi-off" : "calendar", a.problem() != null ? "Not available" : "No games", a.problem() != null ? a.problem() : "There are no standard games in this month.");
            }
        } else {
            ui.beginScroll(scroll, view, games.size() * ROW);
            for (int i = 0; i < games.size(); i++) {
                Rect row = new Rect(view.x(), view.y() + i * ROW, view.w() - 12, ROW - 5);
                if (ui.c.isVisible(row.x(), row.y(), row.w(), row.h()) && game(ui, row, games.get(i))) {
                    show(games.get(i));
                }
            }
            ui.endScroll(scroll, view);
        }
        Rect bar = r.bottom(38);
        Settings s = Chess.settings();
        boolean sync = ui.toggle(bar.left(252), "Store new games automatically", s.chessComSync);
        if (sync != s.chessComSync) {
            s.chessComSync = sync;
            Chess.saveSettings();
            a.storeLatest();
        }
        Rect buttons = bar.after(268);
        if (a.isImporting()) {
            ui.c.label(a.imported() + " games added", buttons.x(), buttons.y(), buttons.w() - 116, 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
            ui.progress(new Rect(buttons.x(), buttons.y() + 24, buttons.w() - 116, 6), a.importProgress(), Theme.ACCENT);
            if (ui.button(buttons.right(104), "Stop", "x", Ui.Kind.NORMAL)) {
                a.stopImport();
            }
            return;
        }
        int missing = a.missing().size();
        if (ui.button(buttons.column(0, 2, 10), missing == 0 ? "Month is in your library" : "Add this month (" + missing + ")", missing == 0 ? "check" : "download", Ui.Kind.NORMAL, missing > 0)) {
            a.importMonth();
        }
        if (ui.button(buttons.column(1, 2, 10), "Add all months", "library", Ui.Kind.NORMAL, !a.isLoading() && !a.months().isEmpty())) {
            a.importAll();
        }
    }

    private boolean game(Ui ui, Rect r, GameRecord g) {
        Canvas c = ui.c;
        boolean clicked = ui.card(r, preview != null && preview.record() == g, "chesscom" + g.id());
        int side = Math.max(0, g.playerSide());
        double score = g.result() == GameResult.ABORTED ? -1 : g.result().scoreFor(side);
        int color = score < 0 ? Theme.FAINT : score == 1 ? Charts.WIN : score == 0 ? Charts.LOSS : Charts.DRAW;
        c.round(r.x() + 9, r.cy() - 12, 30, 24, 6, Colors.alpha(color, 0.2f));
        c.label(score < 0 ? "–" : score == 1 ? "W" : score == 0 ? "L" : "½", r.x() + 9, r.cy() - 12, 30, 24, TextStyle.STRONG, Colors.mix(color, Theme.TEXT, 0.35f), Align.CENTER);
        float x = r.x() + 50;
        int rating = g.rating(side ^ 1);
        c.label("vs " + g.name(side ^ 1) + (rating > 0 ? " (" + rating + ")" : ""), x, r.y() + 3, r.w() - 210, 19, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
        c.label((side == Position.WHITE ? "White" : "Black") + " · " + (g.plies() + 1) / 2 + " moves" + (g.opening().isEmpty() ? "" : " · " + g.opening()), x, r.y() + 22, r.w() - 210, 17, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        c.icon(TimeControlPicker.icon(g.category()), r.right() - 142, r.y() + 13, 13, TimeControlPicker.color(g.category()));
        c.label(g.control().isUnlimited() ? "Daily" : g.control().label(), r.right() - 130, r.y() + 3, 118, 19, TextStyle.SMALL_STRONG, Theme.TEXT, Align.LEFT);
        c.label(GameList.date(g.time()), r.right() - 149, r.y() + 22, 140, 17, TextStyle.SMALL, Theme.FAINT, Align.LEFT);
        return clicked;
    }

    private void show(GameRecord g) {
        preview = new ReplaySource(g, false);
        ticked = System.currentTimeMillis();
    }

    private void preview(Ui ui, Rect r, ChessComAccount a) {
        Canvas c = ui.c;
        ui.panel(r);
        if (preview == null) {
            ui.empty(r.inset(20), "monitor-play", "Choose a game", "It can be replayed here, shown on a board in your world or analysed in Game Review.");
            return;
        }
        long now = System.currentTimeMillis();
        for (ticked = Math.max(ticked, now - 500); ticked + 50 <= now; ticked += 50) {
            preview.tick();
        }
        GameRecord g = preview.record();
        Rect in = r.inset(16, 12);
        boolean flipped = g.playerSide() == Position.BLACK;
        float size = Math.min(in.w(), in.h() - 2 * 26 - 24 - 40 - 78);
        player(ui, in.top(24), preview, flipped ? Position.WHITE : Position.BLACK);
        Rect board = new Rect(in.cx() - size / 2, in.y() + 27, size, size);
        int last = preview.shownPly() > 0 ? preview.game().plies().get(preview.shownPly() - 1).move() : 0;
        BoardView.thumbnail(ui, board, preview.position(), flipped, last);
        Rect below = in.below(27 + size + 3);
        player(ui, below.top(24), preview, flipped ? Position.BLACK : Position.WHITE);
        c.label(preview.status(), below.x(), below.y() + 25, below.w(), 20, TextStyle.SMALL_STRONG, Theme.ACCENT, Align.CENTER);
        Rect keys = new Rect(below.cx() - 100, below.y() + 46, 200, 32);
        if (ui.iconButton(keys.column(0, 5, 6), "chevrons-left", "Start")) {
            preview.show(0);
        }
        if (ui.iconButton(keys.column(1, 5, 6), "chevron-left", "Back")) {
            preview.setPlaying(false);
            preview.show(preview.shownPly() - 1);
        }
        if (ui.iconButton(keys.column(2, 5, 6), preview.isPlaying() ? "pause" : "play", preview.isPlaying() ? "Pause" : "Play", preview.isPlaying(), true)) {
            preview.setPlaying(!preview.isPlaying());
        }
        if (ui.iconButton(keys.column(3, 5, 6), "chevron-right", "Forward")) {
            preview.setPlaying(false);
            preview.show(preview.shownPly() + 1);
        }
        if (ui.iconButton(keys.column(4, 5, 6), "chevrons-right", "End")) {
            preview.show(preview.game().size());
        }
        Rect b = in.bottom(72);
        if (ui.button(b.top(33), "Open in Game Review", "scan-search", Ui.Kind.PRIMARY)) {
            review(g);
            return;
        }
        WorldBoard world = Chess.boards().nearestChessCom();
        Rect row = b.bottom(33);
        if (ui.button(row.column(0, 2, 8), "Show on my board", "armchair", Ui.Kind.NORMAL, world != null)) {
            Chess.boards().showChessCom(world, g);
            Minecraft.getInstance().setScreen(null);
        }
        ui.tooltip(row.column(0, 2, 8), world == null ? "Place a Chess.com board in your world first." : "Replays the game on the nearest Chess.com board.");
        if (ui.button(row.column(1, 2, 8), "On Chess.com", "link", Ui.Kind.NORMAL, g.link() != null)) {
            browse(g.link());
        }
    }

    private static void player(Ui ui, Rect r, ReplaySource s, int side) {
        Canvas c = ui.c;
        c.piece(Chess.settings().pieceArt, Position.piece(side, Position.KING), r.x(), r.y() + 2, 20, 1);
        c.label(s.name(side) + (s.detail(side).isEmpty() ? "" : " (" + s.detail(side) + ")"), r.x() + 26, r.y(), r.w() - 100, r.h(), TextStyle.STRONG, Theme.TEXT, Align.LEFT);
        long clock = s.clock(side);
        if (clock >= 0) {
            c.label(dev.ultimatechess.core.chess.ChessClock.format(clock), r.right() - 70, r.y(), 70, r.h(), TextStyle.STRONG, Theme.MUTED, Align.RIGHT);
        }
    }

    /** Opens a game in Game Review, which needs it in the library. */
    public static void review(GameRecord g) {
        GameRecord stored = Chess.library().findSame(g);
        if (stored == null) {
            try {
                Chess.library().save(g);
                stored = g;
            } catch (IOException e) {
                Chess.LOG.error("Cannot store the game", e);
                Toasts.show("triangle-alert", "Game not saved", String.valueOf(e.getMessage()), Theme.RED);
                return;
            }
        }
        Navigation.review(stored.id());
    }

    // --------------------------------------------------------------- daily

    private void dailyGames(Ui ui, Rect r, ChessComAccount a) {
        List<ChessComClient.OngoingGame> games = a.ongoing();
        Canvas c = ui.c;
        c.label("Moves appear here and on a Chess.com board as soon as Chess.com publishes them. Live games are only published after they are finished.",
                r.x(), r.bottom() - 18, r.w(), 18, TextStyle.CAPTION, Theme.FAINT, Align.LEFT);
        Rect view = r.top(r.h() - 26);
        if (games.isEmpty()) {
            ui.empty(view, "hourglass", "No Daily games in progress", "Correspondence games that are still running are listed here.");
            return;
        }
        ui.beginScroll(scroll, view, games.size() * ROW);
        for (int i = 0; i < games.size(); i++) {
            ChessComClient.OngoingGame g = games.get(i);
            Rect row = new Rect(view.x(), view.y() + i * ROW, view.w() - 12, ROW - 5);
            if (!c.isVisible(row.x(), row.y(), row.w(), row.h())) {
                continue;
            }
            if (ui.card(row, g.url().equals(dailyUrl), "daily" + g.url())) {
                dailyUrl = g.url();
            }
            int side = side(a, g);
            boolean turn = g.turn() == side;
            c.icon(turn ? "bell" : "hourglass", row.x() + 24, row.cy(), 17, turn ? Theme.ACCENT : Theme.FAINT);
            c.label("vs " + (side == Position.WHITE ? g.black() : g.white()), row.x() + 50, row.y() + 3, row.w() - 200, 19, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
            c.label((side == Position.WHITE ? "White" : "Black") + " · move " + Position.fromFen(g.fen()).fullmoveNumber(), row.x() + 50, row.y() + 22, row.w() - 200, 17, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
            c.label((turn ? (side(a, g) == 0 ? g.white() : g.black()) + " to move" : "Waiting") + ChessComSource.left(g.moveBy()), row.right() - 250, row.y(), 236, row.h(), TextStyle.SMALL_STRONG, turn ? Theme.ACCENT : Theme.MUTED, Align.RIGHT);
        }
        ui.endScroll(scroll, view);
    }

    private static int side(ChessComAccount a, ChessComClient.OngoingGame g) {
        return g.black().equalsIgnoreCase(a.user()) ? Position.BLACK : Position.WHITE;
    }

    private void dailyPreview(Ui ui, Rect r, ChessComAccount a) {
        Canvas c = ui.c;
        ui.panel(r);
        ChessComClient.OngoingGame g = a.ongoing().stream().filter(x -> x.url().equals(dailyUrl)).findFirst().orElse(null);
        if (g == null) {
            ui.empty(r.inset(20), "hourglass", "Choose a game", "The current position is shown here.");
            return;
        }
        if (!g.equals(dailyShown)) {
            dailyShown = g;
            dailyGame = g.toGame();
        }
        Rect in = r.inset(16, 12);
        boolean flipped = side(a, g) == Position.BLACK;
        float size = Math.min(in.w(), in.h() - 2 * 26 - 120);
        c.label(flipped ? g.white() : g.black(), in.x(), in.y(), in.w(), 24, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
        BoardView.thumbnail(ui, new Rect(in.cx() - size / 2, in.y() + 27, size, size), dailyGame.position(), flipped, dailyGame.lastMove());
        Rect below = in.below(27 + size + 3);
        c.label(flipped ? g.black() : g.white(), below.x(), below.y(), below.w(), 24, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
        c.paragraph("Moves are made on Chess.com. There is no analysis while a game is running, because the rules forbid engine help.", below.x(), below.y() + 30, below.w(), TextStyle.SMALL, Theme.MUTED);
        if (ui.button(in.bottom(34), "Open on Chess.com", "link", Ui.Kind.PRIMARY)) {
            browse(g.url());
        }
    }

    /** Opens a page of Chess.com, and nothing else, in the browser. */
    private static void browse(String url) {
        if (url != null && url.matches("https://(www\\.)?chess\\.com/[\\x21-\\x7e]*")) {
            Util.getPlatform().openUri(URI.create(url));
        }
    }
}
