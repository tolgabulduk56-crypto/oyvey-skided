package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.Settings;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.online.LocalHost;
import dev.ultimatechess.client.online.Online;
import dev.ultimatechess.client.online.OnlineSession;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.InviteBox;
import dev.ultimatechess.client.ui.Page;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.ui.TextField;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.TimeControlPicker;
import dev.ultimatechess.client.ui.Toasts;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.core.chess.RatingCategory;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.protocol.ServerMessage;
import java.util.List;
import net.minecraft.client.Minecraft;

/** Connection to a chess server, matchmaking, invitations and running games. */
public final class OnlinePage extends Page {
    private final TextField address = new TextField(120);
    private final TextField port = new TextField(5);
    private final InviteBox invite = new InviteBox();
    private final TimeControlPicker time = new TimeControlPicker(TimeControl.of(5, 0), true);
    private final Ui.Scroll live = new Ui.Scroll();
    private int tab;
    private boolean ranked;
    private long refreshed;

    @Override
    public void opened() {
        Settings s = Chess.settings();
        address.set(s.server);
        port.set(String.valueOf(s.hostPort));
        refreshed = 0;
    }

    /** Shows the form for invitations. */
    public void invite() {
        tab = 0;
    }

    @Override
    public void render(Ui ui, Rect area) {
        Online online = Chess.online();
        if (!online.isOnline()) {
            offline(ui, area, online);
            return;
        }
        Canvas c = ui.c;
        ui.title(area, "Online Multiplayer", online.isGuest() ? "You are a guest. Friendly games only." : "Signed in as " + online.name() + ".");
        Rect off = new Rect(area.right() - 124, area.y(), 124, 36);
        if (ui.button(off, "Disconnect", "log-out", Ui.Kind.NORMAL)) {
            online.disconnect();
            return;
        }
        String text = online.serverName() + "  ·  " + online.players() + (online.players() == 1 ? " player" : " players") + (online.latency() < 0 ? "" : "  ·  " + online.latency() + " ms");
        float w = Math.min(420, c.width(text, TextStyle.SMALL));
        c.circle(off.x() - w - 28, off.cy(), 4, Theme.GREEN);
        c.label(text, off.x() - w - 18, off.y(), w + 2, 36, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        if (!online.isPrivate()) {
            Rect warn = new Rect(off.x() - w - 58, off.cy() - 10, 20, 20);
            c.icon("triangle-alert", warn.cx(), warn.cy(), 16, Theme.ORANGE);
            ui.tooltip(warn, "This connection is not encrypted. Use a wss:// address for servers on the internet.");
        }
        String watch = "Watch live games" + (online.games() > 0 ? " (" + online.games() + ")" : "");
        Rect tabs = area.below(62).top(38);
        tab = online.host().isRunning() ? ui.tabs(tabs, tab, "Play", watch, "Your server") : ui.tabs(tabs, Math.min(tab, 1), "Play", watch);
        Rect body = area.below(114);
        if (tab == 2) {
            hosted(ui, body.top(236), online.host());
            return;
        }
        if (tab == 1) {
            live(ui, body, online);
            return;
        }
        match(ui, body.left(body.w() * 0.58f - 9), online);
        invite.render(ui, body.right(body.w() * 0.42f - 9));
    }

    // --------------------------------------------------------- connection

    private void offline(Ui ui, Rect area, Online online) {
        Canvas c = ui.c;
        Settings s = Chess.settings();
        ui.title(area, "Online Multiplayer", "Connect to a chess server, host one yourself, or invite somebody on this Minecraft server.");
        Rect left = area.below(66).left(area.w() * 0.58f - 9);
        Rect connect = left.top(282);
        ui.panel(connect);
        Rect in = connect.inset(18, 16);
        c.text("Chess server", in.x(), in.y(), TextStyle.HEADING, Theme.TEXT);
        String about = "Worldwide games need a server that both players can reach. There is no official one: use the address of a friend or a community, or run the server program that comes with this mod.";
        c.paragraph(about, in.x(), in.y() + 26, in.w(), TextStyle.SMALL, Theme.MUTED);
        ui.textField(address, in.below(84).top(38), "chess.example.com or 192.168.1.20:27960", "server");
        Rect options = in.below(130).top(24);
        boolean guest = ui.toggle(options.column(0, 2, 16), "Play as a guest", s.guest);
        ui.tooltip(options.column(0, 2, 16), "Guests can play friendly games. Ranked games need your verified Minecraft account.");
        boolean auto = ui.toggle(options.column(1, 2, 16), "Connect at game start", s.autoConnect);
        if (guest != s.guest || auto != s.autoConnect) {
            s.guest = guest;
            s.autoConnect = auto;
            Chess.saveSettings();
        }
        boolean busy = online.state() != Online.State.OFFLINE;
        Rect act = in.below(166).top(40);
        if (busy || online.retryIn() >= 0) {
            c.round(act.x(), act.y(), act.w() - 110, act.h(), 8, 0xFF16181E);
            ui.spinner(act.x() + 20, act.cy(), 8, Theme.ACCENT);
            String state = busy ? online.state() == Online.State.CONNECTING ? "Connecting…" : "Signing in with your Minecraft account…" : "Trying again in " + online.retryIn() + " s";
            c.label(state, act.x() + 40, act.y(), act.w() - 160, act.h(), TextStyle.STRONG, Theme.TEXT, Align.LEFT);
            if (ui.button(act.right(100), "Cancel", null, Ui.Kind.NORMAL)) {
                online.disconnect();
            }
        } else if (ui.button(act, "Connect", "log-in", Ui.Kind.PRIMARY, !address.text().isBlank()) || address.submitted() && !address.text().isBlank()) {
            s.server = address.text().trim();
            Chess.saveSettings();
            online.connect();
        }
        if (online.problem() != null) {
            c.icon("triangle-alert", in.x() + 8, in.y() + 224, 15, Theme.ORANGE);
            c.paragraph(online.problem(), in.x() + 24, in.y() + 216, in.w() - 24, TextStyle.SMALL, Theme.ORANGE);
        }
        host(ui, left.below(296), online);
        invite.render(ui, area.below(66).right(area.w() * 0.42f - 9));
    }

    private void host(Ui ui, Rect r, Online online) {
        Canvas c = ui.c;
        LocalHost host = online.host();
        ui.panel(r);
        Rect in = r.inset(18, 16);
        c.text("Host on this computer", in.x(), in.y(), TextStyle.HEADING, Theme.TEXT);
        c.paragraph("Runs a chess server inside your game for as long as Minecraft is open. Friends in the same network can connect at once. Friends elsewhere need a port forwarding in your router or a tunnel.",
                in.x(), in.y() + 26, in.w(), TextStyle.SMALL, Theme.MUTED);
        Rect row = in.below(86).top(38);
        if (host.isRunning()) {
            running(ui, row, in.below(134), host);
            return;
        }
        c.label("Port", row.x(), row.y(), 34, 38, TextStyle.BODY, Theme.MUTED, Align.LEFT);
        ui.textField(port, new Rect(row.x() + 40, row.y(), 110, 38), "27960", null);
        int number = port.text().matches("\\d{4,5}") ? Integer.parseInt(port.text()) : 0;
        boolean valid = number >= 1024 && number <= 65535;
        if (ui.button(new Rect(row.x() + 162, row.y(), row.w() - 162, 38), host.isStarting() ? "Starting…" : "Start server and connect", "server", Ui.Kind.NORMAL, valid && !host.isStarting())) {
            Chess.settings().hostPort = number;
            Chess.saveSettings();
            host.start();
        }
        if (host.problem() != null) {
            c.paragraph(host.problem(), in.x(), in.y() + 134, in.w(), TextStyle.SMALL, Theme.RED);
        } else if (!valid) {
            c.label("Choose a port between 1024 and 65535.", in.x(), in.y() + 134, in.w(), 18, TextStyle.SMALL, Theme.RED, Align.LEFT);
        }
    }

    private static void hosted(Ui ui, Rect r, LocalHost host) {
        Canvas c = ui.c;
        ui.panel(r);
        Rect in = r.inset(18, 16);
        c.text("Your chess server", in.x(), in.y(), TextStyle.HEADING, Theme.TEXT);
        c.paragraph("It runs for as long as Minecraft is open. Friends elsewhere need a port forwarding in your router (TCP port " + host.port() + ") or a tunnel. Players, ratings and games are kept on this computer.",
                in.x(), in.y() + 28, in.w(), TextStyle.SMALL, Theme.MUTED);
        running(ui, in.below(80).top(38), in.below(132), host);
    }

    /** State of the hosted server with addresses to share. */
    private static void running(Ui ui, Rect row, Rect below, LocalHost host) {
        Canvas c = ui.c;
        c.circle(row.x() + 6, row.cy(), 4, Theme.GREEN);
        c.label("Running · " + host.connections() + (host.connections() == 1 ? " connection" : " connections"), row.x() + 18, row.y(), row.w() - 130, 38, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
        if (ui.button(row.right(110), "Stop", "x", Ui.Kind.NORMAL)) {
            host.stop();
        }
        List<String> all = LocalHost.addresses();
        c.label(all.isEmpty() ? "No local network was found." : "Address for friends in your network (click to copy):", below.x(), below.y(), below.w(), 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        float x = below.x();
        for (String a : all) {
            String full = a + ":" + host.port();
            float w = c.width(full, TextStyle.STRONG) + 28;
            if (x + w > below.right()) {
                break;
            }
            if (ui.button(new Rect(x, below.y() + 24, w, 32), full, null, Ui.Kind.NORMAL)) {
                Minecraft.getInstance().keyboardHandler.setClipboard(full);
                Toasts.show("copy", "Copied", "Send " + full + " to your friends.", Theme.ACCENT);
            }
            x += w + 8;
        }
    }

    // -------------------------------------------------------- matchmaking

    private void match(Ui ui, Rect r, Online online) {
        Canvas c = ui.c;
        ui.panel(r);
        Rect in = r.inset(18, 16);
        ServerMessage.Seeking seeking = online.seeking();
        OnlineSession running = online.running();
        if (running != null) {
            c.text("Your game is running", in.x(), in.y(), TextStyle.HEADING, Theme.TEXT);
            c.paragraph(running.name(0) + " – " + running.name(1) + "\n" + running.status(), in.x(), in.y() + 30, in.w(), TextStyle.BODY, Theme.MUTED);
            if (ui.button(in.below(88).top(42), "Return to the game", "swords", Ui.Kind.PRIMARY)) {
                Chess.sessions().focus(running);
                ChessScreen.open(Section.PLAY);
            }
            return;
        }
        if (seeking != null) {
            searching(ui, in, online, seeking);
            return;
        }
        if (online.isGuest()) {
            ranked = false;
        }
        c.text("Find an opponent", in.x(), in.y(), TextStyle.HEADING, Theme.TEXT);
        Rect kinds = in.below(32).top(96);
        for (int i = 0; i < 2; i++) {
            boolean usable = i == 0 || !online.isGuest();
            if (kind(ui, kinds.column(i, 2, 12), i == 1, ranked == (i == 1), usable) && usable) {
                ranked = i == 1;
            }
        }
        c.label("Time control", in.x(), in.y() + 142, in.w(), 18, TextStyle.SMALL_STRONG, Theme.MUTED, Align.LEFT);
        time.render(ui, in.below(166).top(time.height(true)), true);
        float y = 166 + time.height(true) + 14;
        RatingCategory cat = time.value().category();
        ServerMessage.RatingInfo info = online.ratings().get(cat);
        String effect;
        if (ranked) {
            effect = info == null || info.games() == 0 ? "Your first ranked " + cat.label() + " game. You start at 1200." : "Your " + cat.label() + " rating of " + info.rating() + (info.provisional() ? " (provisional)" : "") + " will change with the result.";
        } else {
            effect = "Friendly: no rating changes, whatever the result.";
        }
        c.icon(ranked ? "trending-up" : "shield", in.x() + 8, in.y() + y + 10, 16, ranked ? Theme.ACCENT : Theme.BLUE);
        c.label(effect, in.x() + 24, in.y() + y, in.w() - 24, 20, TextStyle.BODY, Theme.TEXT, Align.LEFT);
        if (ui.button(in.below(y + 32).top(44), ranked ? "Find a ranked opponent" : "Find a friendly opponent", "search", Ui.Kind.PRIMARY)) {
            online.seek(time.value(), ranked);
        }
        c.paragraph("Engine, hints and coach are switched off during online games. Afterwards every game can be reviewed for free.", in.x(), in.y() + y + 88, in.w(), TextStyle.SMALL, Theme.FAINT);
    }

    private static boolean kind(Ui ui, Rect r, boolean rankedKind, boolean on, boolean usable) {
        Canvas c = ui.c;
        Object id = "match kind" + rankedKind;
        int color = rankedKind ? Theme.ACCENT : Theme.BLUE;
        float hot = ui.animate(id, usable && ui.hover(r), 18);
        c.round(r.x(), r.y(), r.w(), r.h(), 10, on ? Colors.mix(Theme.RAISED, color, 0.18f) : Colors.mix(Theme.RAISED, Theme.HOVER, hot));
        if (on) {
            c.border(r.x(), r.y(), r.w(), r.h(), 10, 1.6f, color);
        }
        c.icon(rankedKind ? "trophy" : "handshake", r.x() + 24, r.y() + 24, 20, usable ? color : Theme.FAINT);
        c.label(rankedKind ? "Ranked" : "Friendly", r.x() + 44, r.y() + 12, r.w() - 50, 24, TextStyle.HEADING, usable ? Theme.TEXT : Theme.FAINT, Align.LEFT);
        String text = !usable ? "Needs a verified Minecraft account. Reconnect without guest mode." : rankedKind ? "Changes your rating and counts for the leaderboard." : "Just for fun. Never changes a rating.";
        c.paragraph(text, r.x() + 14, r.y() + 46, r.w() - 28, TextStyle.SMALL, Theme.MUTED);
        return usable && ui.click(id, r);
    }

    private static void searching(Ui ui, Rect in, Online online, ServerMessage.Seeking s) {
        Canvas c = ui.c;
        TimeControl tc = new TimeControl(s.base(), s.increment());
        Rect box = in.center(in.w(), 250);
        ui.spinner(box.cx(), box.y() + 34, 24, Theme.ACCENT);
        c.label("Looking for an opponent…", box.x(), box.y() + 74, box.w(), 28, TextStyle.TITLE, Theme.TEXT, Align.CENTER);
        c.label((s.ranked() ? "Ranked" : "Friendly") + " · " + tc.label() + " " + tc.category().label(), box.x(), box.y() + 106, box.w(), 20, TextStyle.BODY, s.ranked() ? Theme.ACCENT : Theme.BLUE, Align.CENTER);
        int t = online.seekingSeconds();
        c.label(t / 60 + ":" + (t % 60 < 10 ? "0" : "") + t % 60 + (s.ranked() ? "  ·  rating difference up to " + s.range() : ""), box.x(), box.y() + 130, box.w(), 20, TextStyle.SMALL, Theme.MUTED, Align.CENTER);
        c.label("You can close this screen. The game opens as soon as somebody is found.", box.x(), box.y() + 154, box.w(), 20, TextStyle.SMALL, Theme.FAINT, Align.CENTER);
        if (ui.button(new Rect(box.cx() - 80, box.y() + 190, 160, 40), "Cancel", "x", Ui.Kind.NORMAL)) {
            online.cancelSeek();
        }
    }

    // --------------------------------------------------------- spectating

    private void live(Ui ui, Rect r, Online online) {
        Canvas c = ui.c;
        if (System.currentTimeMillis() - refreshed > 4000) {
            refreshed = System.currentTimeMillis();
            online.refreshLiveGames();
        }
        List<ServerMessage.GameInfo> games = online.liveGames();
        if (games.isEmpty()) {
            ui.empty(r, "eye", "No games to watch right now", "As soon as somebody plays on this server, the game appears here.");
            return;
        }
        ui.beginScroll(live, r, games.size() * 62);
        for (int i = 0; i < games.size(); i++) {
            ServerMessage.GameInfo g = games.get(i);
            Rect row = new Rect(r.x(), r.y() + i * 62, r.w() - 12, 54);
            if (!c.isVisible(row.x(), row.y(), row.w(), row.h())) {
                continue;
            }
            boolean clicked = ui.card(row, false, "live" + g.id());
            TimeControl tc = new TimeControl(g.base(), g.increment());
            c.icon(TimeControlPicker.icon(tc.category()), row.x() + 24, row.cy(), 18, TimeControlPicker.color(tc.category()));
            c.label(player(g.white(), g.whiteRating()) + "  –  " + player(g.black(), g.blackRating()), row.x() + 50, row.y() + 8, row.w() * 0.55f, 20, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
            int plies = g.moves() == null || g.moves().isBlank() ? 0 : g.moves().trim().split(" ").length;
            c.label((g.ranked() ? "Ranked " : "Friendly ") + (tc.isUnlimited() ? "without clock" : tc.label()) + " · move " + (plies / 2 + 1), row.x() + 50, row.y() + 28, row.w() * 0.5f, 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
            c.icon("eye", row.right() - 170, row.cy(), 15, Theme.FAINT);
            c.label(String.valueOf(g.spectators()), row.right() - 158, row.y(), 40, row.h(), TextStyle.SMALL, Theme.MUTED, Align.LEFT);
            if (ui.button(new Rect(row.right() - 110, row.cy() - 17, 98, 34), "Watch", "eye", Ui.Kind.NORMAL) || clicked) {
                online.watch(g.id());
            }
        }
        ui.endScroll(live, r);
    }

    private static String player(String name, int rating) {
        return rating > 0 ? name + " (" + rating + ")" : name;
    }
}
