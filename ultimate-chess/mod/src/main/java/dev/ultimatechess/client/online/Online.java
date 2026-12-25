package dev.ultimatechess.client.online;

import com.mojang.authlib.exceptions.AuthenticationException;
import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.UltimateChess;
import dev.ultimatechess.client.game.GameSession;
import dev.ultimatechess.client.sound.Sounds;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.Navigation;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Toasts;
import dev.ultimatechess.client.world.WorldBoard;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.RatingCategory;
import dev.ultimatechess.core.chess.San;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.library.GameRecord;
import dev.ultimatechess.core.protocol.ClientMessage;
import dev.ultimatechess.core.protocol.Protocol;
import dev.ultimatechess.core.protocol.ServerConnection;
import dev.ultimatechess.core.protocol.ServerMessage;
import java.net.URI;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;

/**
 * Connection to a chess server: login, matchmaking, invitations, spectating and profiles. Everything
 * here runs on the client thread; the network only delivers messages.
 */
public final class Online {
    public enum State {
        OFFLINE, CONNECTING, SIGNING_IN, ONLINE
    }

    public static final int DEFAULT_PORT = 27960;
    private static final int[] RETRY_SECONDS = {2, 4, 8, 15, 30, 60};

    private final class Link implements ServerConnection.Listener {
        final ServerConnection connection = new ServerConnection(this);
        final boolean guest = Chess.settings().guest;
        final URI uri;

        Link(URI uri) {
            this.uri = uri;
        }

        private void run(Runnable task) {
            Chess.onClient(() -> {
                if (link == this) {
                    task.run();
                }
            });
        }

        @Override
        public void onOpen() {
            run(() -> {
                state = State.SIGNING_IN;
                connection.send(new ClientMessage.Hello(Protocol.VERSION, version(), user().getName(), guest));
            });
        }

        @Override
        public void onMessage(ServerMessage message) {
            run(() -> receive(this, message));
        }

        @Override
        public void onClosed(String reason) {
            run(() -> closed(reason));
        }
    }

    private final Map<String, OnlineSession> sessions = new LinkedHashMap<>();
    private final Map<String, Invitation> invitations = new LinkedHashMap<>();
    private final Map<RatingCategory, ServerMessage.Leaderboard> leaderboards = new EnumMap<>(RatingCategory.class);
    private final Rooms rooms = new Rooms(this);
    private final LocalHost host = new LocalHost();
    private Link link;
    private State state = State.OFFLINE;
    private String problem;
    /** Stay connected: reconnect when the connection breaks. */
    private boolean wanted;
    private boolean autoTried;
    private int attempts;
    private long retryAt;

    private String name = "";
    private boolean guest;
    private String serverName = "";
    private int players;
    private int games;
    private Map<RatingCategory, ServerMessage.RatingInfo> ratings = Map.of();

    private ServerMessage.Seeking seeking;
    private long seekingSince;
    private int invitedColor = 2;
    private String watching;
    private List<ServerMessage.GameInfo> liveGames = List.of();
    private String profileName;
    private ServerMessage.Profile profile;
    private ServerMessage.History history;
    private boolean profileMissing;

    // --------------------------------------------------------- connection

    private static User user() {
        return Minecraft.getInstance().getUser();
    }

    private static String version() {
        return FabricLoader.getInstance().getModContainer(UltimateChess.MOD_ID).map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("dev");
    }

    public State state() {
        return state;
    }

    public boolean isOnline() {
        return state == State.ONLINE;
    }

    /** Why the last connection attempt failed, or null. */
    public String problem() {
        return problem;
    }

    /** Seconds until the next automatic attempt, or -1. */
    public int retryIn() {
        return wanted && state == State.OFFLINE ? (int) Math.max(0, (retryAt - System.currentTimeMillis()) / 1000 + 1) : -1;
    }

    public String name() {
        return name;
    }

    public boolean isGuest() {
        return guest;
    }

    public String serverName() {
        return serverName;
    }

    public int players() {
        return players;
    }

    public int games() {
        return games;
    }

    public int latency() {
        return link == null ? -1 : link.connection.latency();
    }

    /** Whether the connection is encrypted or stays inside the local network. */
    public boolean isPrivate() {
        if (link == null || "wss".equals(link.uri.getScheme())) {
            return true;
        }
        return link.uri.getHost().matches("localhost|127\\..*|10\\..*|192\\.168\\..*|172\\.(1[6-9]|2\\d|3[01])\\..*|\\[.*");
    }

    public LocalHost host() {
        return host;
    }

    public Rooms rooms() {
        return rooms;
    }

    /** Connects to the server from the settings. */
    public void connect() {
        attempts = 0;
        wanted = true;
        open();
    }

    private void open() {
        drop();
        problem = null;
        URI uri;
        try {
            uri = ServerConnection.parseAddress(Chess.settings().server, DEFAULT_PORT);
        } catch (IllegalArgumentException e) {
            problem = e.getMessage();
            wanted = false;
            return;
        }
        state = State.CONNECTING;
        link = new Link(uri);
        link.connection.connect(uri);
    }

    public void disconnect() {
        wanted = false;
        problem = null;
        drop();
        reset();
    }

    private void drop() {
        Link old = link;
        link = null;
        state = State.OFFLINE;
        if (old != null) {
            old.connection.close();
        }
    }

    /** Forgets everything that is only true while connected. */
    private void reset() {
        state = State.OFFLINE;
        invitations.clear();
        seeking = null;
        watching = null;
        liveGames = List.of();
        leaderboards.clear();
        players = 0;
        games = 0;
        rooms.left();
        for (OnlineSession s : List.copyOf(sessions.values())) {
            if (s.isSpectator() || !wanted) {
                sessions.remove(s.id());
                if (!s.isOver()) {
                    Chess.sessions().remove(s);
                }
            }
        }
    }

    private void closed(String reason) {
        link = null;
        boolean was = state == State.ONLINE;
        problem = problem == null ? reason : problem;
        reset();
        if (wanted) {
            retryAt = System.currentTimeMillis() + RETRY_SECONDS[Math.min(attempts, RETRY_SECONDS.length - 1)] * 1000L;
            attempts++;
            if (was) {
                Toasts.show("wifi-off", "Connection lost", "Trying to reconnect to the chess server.", Theme.ORANGE);
            }
        }
    }

    public void send(ClientMessage message) {
        if (link != null && state == State.ONLINE) {
            link.connection.send(message);
        }
    }

    public void tick() {
        if (!autoTried) {
            autoTried = true;
            if (Chess.settings().autoConnect && !Chess.settings().server.isBlank()) {
                connect();
            }
        }
        if (wanted && state == State.OFFLINE && System.currentTimeMillis() >= retryAt) {
            open();
        }
        rooms.tick();
        sessions.values().removeIf(GameSession::isClosed);
    }

    public void close() {
        wanted = false;
        drop();
        host.stop();
    }

    // -------------------------------------------------------------- login

    /**
     * Proves the Minecraft account to Mojang. The access token never reaches the chess server, and the
     * proof only works for the address this client is connected to.
     */
    private void prove(Link l, String challenge) {
        if (l.guest || challenge == null || challenge.length() < 16 || challenge.length() > 100) {
            fail("The server sent an unexpected login request.");
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        String serverId = Protocol.loginHash(challenge, Protocol.host(l.uri.getAuthority()));
        CompletableFuture.supplyAsync(() -> {
            try {
                mc.services().sessionService().joinServer(user().getProfileId(), user().getAccessToken(), serverId);
                return true;
            } catch (AuthenticationException e) {
                Chess.LOG.info("Mojang did not confirm the account: {}", e.toString());
                return false;
            }
        }).whenComplete((ok, error) -> l.run(() -> {
            if (error == null && ok) {
                l.connection.send(new ClientMessage.Authenticate());
            } else {
                fail("Mojang could not confirm your Minecraft account. Restart the launcher, or join as a guest for friendly games.");
            }
        }));
    }

    private void fail(String text) {
        wanted = false;
        problem = text;
        drop();
        reset();
    }

    // ----------------------------------------------------------- messages

    private void receive(Link l, ServerMessage message) {
        switch (message) {
            case ServerMessage.Challenge m -> prove(l, m.serverId());
            case ServerMessage.Welcome m -> welcome(m);
            case ServerMessage.Problem m -> problem(m);
            case ServerMessage.Pong m -> {
            }
            case ServerMessage.Online m -> {
                players = m.players();
                games = m.games();
            }
            case ServerMessage.Seeking m -> {
                if (m.searching() && seeking == null) {
                    seekingSince = System.currentTimeMillis();
                }
                seeking = m.searching() ? m : null;
            }
            case ServerMessage.Invited m -> invited(m);
            case ServerMessage.InviteSent m -> invitations.put(m.id(), new Invitation(m.id(), m.to(), 0, new TimeControl(m.base(), m.increment()), invitedColor, false, false));
            case ServerMessage.InviteClosed m -> inviteClosed(m);
            case ServerMessage.Game m -> game(m.game(), m.side());
            case ServerMessage.Moved m -> with(m.game(), s -> {
                if (!s.moved(m)) {
                    send(new ClientMessage.Watch(m.game()));
                }
            });
            case ServerMessage.Ended m -> with(m.game(), s -> ended(s, m));
            case ServerMessage.DrawOffered m -> with(m.game(), s -> {
                s.drawOffered(m.side());
                if (s.hasDrawOffer()) {
                    notify(s, "handshake", "Draw offer", s.name(m.side()) + " offers a draw.", s::hasDrawOffer);
                }
            });
            case ServerMessage.DrawDeclined m -> with(m.game(), OnlineSession::drawDeclined);
            case ServerMessage.RematchOffered m -> with(m.game(), s -> {
                s.rematchOffered(m.side());
                if (s.hasRematchOffer()) {
                    notify(s, "repeat", "Rematch?", s.name(m.side()) + " would like to play again.", s::hasRematchOffer);
                }
            });
            case ServerMessage.Presence m -> with(m.game(), s -> s.presence(m));
            case ServerMessage.Reacted m -> with(m.game(), s -> s.reacted(m.side(), m.phrase()));
            case ServerMessage.Games m -> liveGames = m.games() == null ? List.of() : m.games();
            case ServerMessage.Leaderboard m -> leaderboards.put(m.category(), m);
            case ServerMessage.Profile m -> profile(m);
            case ServerMessage.History m -> history(m);
            case ServerMessage.Replay m -> replay(m);
            case ServerMessage.Room m -> rooms.joined(m);
            case ServerMessage.Board m -> rooms.board(m.board());
            case ServerMessage.BoardRemoved m -> rooms.removed(m.id());
        }
    }

    /** Whether the player looks at this game right now, so that the page itself tells the news. */
    static boolean isVisible(GameSession s) {
        return ChessScreen.isShowing(Section.PLAY) && Chess.sessions().current() == s;
    }

    static void notify(GameSession s, String icon, String title, String text, BooleanSupplier relevant) {
        Sounds.NOTIFY.play();
        if (!isVisible(s)) {
            Toasts.show(icon, title, text, Theme.ACCENT, () -> !s.isClosed() && relevant.getAsBoolean());
        }
    }

    private void with(String id, Consumer<OnlineSession> action) {
        OnlineSession s = sessions.get(id);
        if (s != null) {
            action.accept(s);
        }
    }

    private void welcome(ServerMessage.Welcome m) {
        boolean back = attempts > 0;
        state = State.ONLINE;
        attempts = 0;
        problem = null;
        name = m.name();
        guest = m.guest();
        serverName = m.server();
        players = m.online();
        ratings = m.ratings() == null ? Map.of() : m.ratings();
        if (back || !ChessScreen.isShowing(Section.ONLINE)) {
            Toasts.show("wifi", back ? "Connected again" : "Connected", serverName + (guest ? " · playing as guest " : " · signed in as ") + name, Theme.GREEN);
        }
    }

    private void problem(ServerMessage.Problem m) {
        if (m.fatal()) {
            problem = m.message();
            wanted = false;
        } else if (m.code().equals("player")) {
            profileMissing = true;
        } else {
            Sounds.ILLEGAL.play();
            Toasts.show("triangle-alert", "Chess server", m.message(), Theme.ORANGE);
        }
    }

    // ------------------------------------------------------------- matches

    public ServerMessage.Seeking seeking() {
        return seeking;
    }

    /** Seconds since the search for an opponent began. */
    public int seekingSeconds() {
        return (int) ((System.currentTimeMillis() - seekingSince) / 1000);
    }

    public void seek(TimeControl control, boolean ranked) {
        send(new ClientMessage.Seek(control.baseSeconds(), control.incrementSeconds(), ranked));
    }

    public void cancelSeek() {
        send(new ClientMessage.CancelSeek());
    }

    public List<Invitation> invitations() {
        return List.copyOf(invitations.values());
    }

    public void invite(String player, TimeControl control, int color) {
        invitedColor = color;
        send(new ClientMessage.Invite(player, control.baseSeconds(), control.incrementSeconds(), color));
    }

    public void answer(Invitation i, boolean accept) {
        invitations.remove(i.id());
        send(new ClientMessage.AnswerInvite(i.id(), accept));
    }

    public void cancel(Invitation i) {
        send(new ClientMessage.CancelInvite(i.id()));
    }

    private void invited(ServerMessage.Invited m) {
        TimeControl tc = new TimeControl(m.base(), m.increment());
        Invitation i = new Invitation(m.id(), m.from(), m.rating(), tc, m.color(), true, false);
        invitations.put(m.id(), i);
        InviteNotice.show(i);
    }

    private void inviteClosed(ServerMessage.InviteClosed m) {
        Invitation i = invitations.remove(m.id());
        if (i == null || m.reason() == null) {
            return;
        }
        String text = switch (m.reason()) {
            case "declined" -> i.incoming() ? null : i.player() + " declined your invitation.";
            case "expired" -> "The invitation has expired.";
            case "cancelled" -> i.incoming() ? i.player() + " withdrew the invitation." : null;
            case "offline" -> i.player() + " has left the server.";
            case "busy" -> i.player() + " is playing another game now.";
            default -> null;
        };
        if (text != null) {
            Toasts.show("message-circle", "Invitation closed", text, Theme.MUTED);
        }
    }

    /** The own unfinished game, or null. */
    public OnlineSession running() {
        for (OnlineSession s : sessions.values()) {
            if (!s.isSpectator() && !s.isOver() && !s.isClosed()) {
                return s;
            }
        }
        return null;
    }

    private void game(ServerMessage.GameInfo g, int side) {
        OnlineSession known = sessions.get(g.id());
        if (known != null && !known.isClosed() && known.playerSide() == side) {
            known.sync(g);
            return;
        }
        WorldBoard shared = Chess.boards().shared(g.board());
        OnlineSession next = new OnlineSession(this, g, side);
        if (side < 0) {
            boolean asked = g.id().equals(watching);
            if (!asked && shared == null) {
                return;
            }
            sessions.put(g.id(), next);
            if (shared != null) {
                Chess.boards().show(shared, next);
            }
            if (asked) {
                watching = null;
                WorldBoard target = Chess.boards().target();
                if (target != null && shared == null) {
                    Chess.boards().attachToTarget(next);
                } else {
                    Chess.sessions().focus(next);
                    ChessScreen.open(Section.PLAY);
                }
            }
            return;
        }
        seeking = null;
        OnlineSession previous = null;
        for (OnlineSession s : sessions.values()) {
            if (!s.isSpectator() && s.isOver() && !s.isClosed() && s.name(0).equals(g.black()) && s.name(1).equals(g.white())) {
                previous = s;
            }
        }
        sessions.put(g.id(), next);
        if (previous != null) {
            boolean shown = Chess.sessions().current() == previous;
            Chess.sessions().replace(previous, next);
            if (shown || Chess.boards().boardOf(next) != null) {
                announce(next);
                return;
            }
            Chess.sessions().focus(next);
        } else {
            Chess.sessions().start(next);
        }
        WorldBoard board = shared != null ? shared : Chess.boards().target();
        if (board != null) {
            Chess.boards().show(board, next);
            Chess.boards().setTarget(null);
            Chess.boards().sit(board, side);
            if (ChessScreen.mayInterrupt()) {
                Minecraft.getInstance().setScreen(null);
            }
        } else if (ChessScreen.mayInterrupt()) {
            ChessScreen.open(Section.PLAY);
        }
        announce(next);
    }

    private static void announce(OnlineSession s) {
        if (isVisible(s)) {
            return;
        }
        String kind = s.isRanked() ? "Ranked · changes your " + s.control().category().label() + " rating" : "Friendly · ratings stay unchanged";
        Toasts.show("swords", "Game against " + s.name(s.playerSide() ^ 1), "You play " + San.sideName(s.playerSide()) + ". " + kind + ".", s.isRanked() ? Theme.ACCENT : Theme.GREEN);
    }

    private void ended(OnlineSession s, ServerMessage.Ended m) {
        s.ended(m);
        int side = s.playerSide();
        if (side < 0) {
            return;
        }
        Integer change = s.ratingChange(side);
        if (change != null) {
            RatingCategory c = s.control().category();
            send(new ClientMessage.GetProfile(name));
            if (isVisible(s)) {
                return;
            }
            Toasts.show("trending-up", c.label() + " rating " + m.after()[side], String.format(Locale.ROOT, "%+d after this ranked game.", change), change >= 0 ? Theme.GREEN : Theme.RED);
        } else if (m.result() == GameResult.ABORTED && !isVisible(s)) {
            Toasts.show("circle-x", "Game cancelled", "It does not count.", Theme.MUTED);
        }
    }

    // ----------------------------------------------------------- spectating

    public List<ServerMessage.GameInfo> liveGames() {
        return liveGames;
    }

    public void refreshLiveGames() {
        send(new ClientMessage.ListGames());
    }

    /** Opens a running game as a spectator. */
    public void watch(String id) {
        OnlineSession known = sessions.get(id);
        if (known != null && !known.isClosed()) {
            Chess.sessions().focus(known);
            ChessScreen.open(Section.PLAY);
            return;
        }
        watching = id;
        send(new ClientMessage.Watch(id));
    }

    // ------------------------------------------------------------ profiles

    /** Own ratings; empty for guests. */
    public Map<RatingCategory, ServerMessage.RatingInfo> ratings() {
        return ratings;
    }

    public ServerMessage.Leaderboard leaderboard(RatingCategory c) {
        return leaderboards.get(c);
    }

    public void refreshLeaderboard(RatingCategory c) {
        send(new ClientMessage.GetLeaderboard(c));
    }

    public void openProfile(String player) {
        profileName = player;
        profile = null;
        history = null;
        profileMissing = false;
        send(new ClientMessage.GetProfile(player));
        send(new ClientMessage.GetHistory(player, 0));
    }

    /** Loads older games of the shown player. */
    public void moreHistory() {
        if (history != null && history.games().size() < history.total()) {
            send(new ClientMessage.GetHistory(history.name(), history.games().size()));
        }
    }

    /** Name of the requested profile, or null. */
    public String profileName() {
        return profileName;
    }

    /** The requested profile, or null while it is loading. */
    public ServerMessage.Profile profile() {
        return profile;
    }

    public ServerMessage.History history() {
        return history;
    }

    public boolean isProfileMissing() {
        return profileMissing;
    }

    private void profile(ServerMessage.Profile m) {
        if (m.name().equalsIgnoreCase(name)) {
            ratings = m.ratings();
        }
        if (m.name().equalsIgnoreCase(profileName)) {
            profile = m;
        }
    }

    private void history(ServerMessage.History m) {
        if (!m.name().equalsIgnoreCase(profileName)) {
            return;
        }
        if (history == null || m.offset() == 0) {
            history = m;
        } else if (m.offset() == history.games().size()) {
            List<ServerMessage.HistoryEntry> all = new ArrayList<>(history.games());
            all.addAll(m.games());
            history = new ServerMessage.History(m.name(), 0, m.total(), all);
        }
    }

    /** Downloads a finished game; it is stored in the library and opened in Game Review. */
    public void openGame(String id) {
        send(new ClientMessage.GetGame(id));
    }

    private void replay(ServerMessage.Replay m) {
        ServerMessage.GameInfo g = m.game();
        ChessGame game = new ChessGame();
        for (String uci : g.moves() == null || g.moves().isBlank() ? new String[0] : g.moves().trim().split(" ")) {
            if (!game.play(game.position().parseUci(uci), -1)) {
                break;
            }
        }
        game.settle(g.result(), g.reason());
        int side = g.white().equalsIgnoreCase(name) ? Position.WHITE : g.black().equalsIgnoreCase(name) ? Position.BLACK : -1;
        GameRecord r = GameRecord.of(game, g.ranked() ? GameRecord.Source.ONLINE_RANKED : GameRecord.Source.ONLINE_FRIENDLY, g.white(), g.black(), g.whiteRating(),
                g.blackRating(), side, new TimeControl(g.base(), g.increment()), m.time());
        GameRecord stored = Chess.library().findSame(r);
        if (stored == null) {
            Chess.reviews().add(r, false);
            stored = r;
        }
        Navigation.review(stored.id());
    }
}
