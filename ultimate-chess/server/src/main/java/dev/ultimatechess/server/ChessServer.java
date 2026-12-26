package dev.ultimatechess.server;

import com.google.gson.JsonParseException;
import com.sun.net.httpserver.HttpServer;
import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.RatingCategory;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.protocol.ClientMessage;
import dev.ultimatechess.core.protocol.Protocol;
import dev.ultimatechess.core.protocol.Reactions;
import dev.ultimatechess.core.protocol.ServerMessage;
import dev.ultimatechess.core.rating.Glicko2;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.java_websocket.WebSocket;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The online backend. It owns the truth: clients only ask for moves, the server checks them, runs
 * the clocks and calculates ratings.
 *
 * <p>All state is confined to one logic thread; network threads only decode messages and hand them
 * over.
 */
public final class ChessServer implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger("UltimateChessServer");
    private static final long LOGIN_MILLIS = 20_000;
    private static final long FIRST_MOVE_MILLIS = 45_000;
    private static final long RECONNECT_MILLIS = 60_000;
    private static final long INVITE_MILLIS = 60_000;
    private static final long KEEP_FINISHED_MILLIS = 120_000;
    private static final long STALE_MILLIS = 6 * 3_600_000L;
    private static final long DAY = 86_400_000L;
    /** Ranked games two particular players can play against each other per day. */
    private static final int MAX_RANKED_PER_PAIR = 3;
    /** Ranked games given up almost immediately before the player has to take a break. */
    private static final int MAX_QUICK_LOSSES = 3;
    private static final long PENALTY_MILLIS = 15 * 60_000;
    private static final int MIN_PLIES = 2;

    private record Invite(String id, Session from, Session to, TimeControl control, int color, long expires) {
    }

    private record CachedBoard(long time, List<PlayerData> order) {
    }

    private final ServerConfig config;
    private final Storage storage;
    private final AccountVerifier verifier;
    private final Network network;
    private final ScheduledExecutorService logic;
    private final SecureRandom random = new SecureRandom();
    private final byte[] salt = new byte[16];
    private HttpServer health;

    private final Map<WebSocket, Session> sessions = new ConcurrentHashMap<>();
    private final Map<String, Session> online = new HashMap<>();
    private final Map<String, LiveGame> games = new LinkedHashMap<>();
    private final Map<String, Invite> invites = new LinkedHashMap<>();
    private final Matchmaker matchmaker = new Matchmaker();
    private final RoomManager rooms = new RoomManager(this);
    private final Map<String, Deque<Long>> rankedPairs = new HashMap<>();
    private final Map<String, Deque<Long>> quickLosses = new HashMap<>();
    private final Map<Session, Long> lastReaction = new HashMap<>();
    private final Map<RatingCategory, CachedBoard> leaderboards = new EnumMap<>(RatingCategory.class);
    private int announcedPlayers = -1;
    private int announcedGames = -1;
    private long lastAnnouncement;
    private long lastMatching;

    public ChessServer(ServerConfig config, Storage storage, AccountVerifier verifier) {
        this.config = config;
        this.storage = storage;
        this.verifier = verifier;
        this.random.nextBytes(salt);
        this.network = new Network(new InetSocketAddress(config.host(), config.port()));
        this.logic = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "Chess server logic");
            t.setDaemon(true);
            return t;
        });
    }

    // ----------------------------------------------------------- lifecycle

    /** Starts listening; returns once the port is open. */
    public void start() throws IOException {
        network.start();
        try {
            if (!network.started.await(10, TimeUnit.SECONDS)) {
                throw new IOException("The server did not start in time.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while starting.");
        }
        if (network.startError != null) {
            close();
            throw new IOException("Port " + config.port() + " cannot be opened: " + network.startError.getMessage(), network.startError);
        }
        logic.scheduleWithFixedDelay(() -> guarded(this::tick), 100, 100, TimeUnit.MILLISECONDS);
        if (config.healthPort() > 0) {
            health = HttpServer.create(new InetSocketAddress(config.host(), config.healthPort()), 0);
            health.createContext("/health", ex -> {
                byte[] body = ("{\"status\":\"ok\",\"players\":" + sessions.size() + "}").getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(200, body.length);
                ex.getResponseBody().write(body);
                ex.close();
            });
            health.start();
        }
        LOG.info("{} is listening on {}:{}", config.name(), config.host(), port());
    }

    public int port() {
        return network.getPort();
    }

    public int connections() {
        return sessions.size();
    }

    @Override
    public void close() {
        if (health != null) {
            health.stop(0);
        }
        try {
            network.stop(1500, "Server is shutting down");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        logic.shutdown();
        try {
            logic.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        storage.close();
    }

    /** The network side: Java-WebSocket callbacks forwarded to the logic thread. */
    private final class Network extends WebSocketServer {
        final CountDownLatch started = new CountDownLatch(1);
        volatile Exception startError;

        Network(InetSocketAddress address) {
            super(address, 2, List.of(new Draft_6455(List.of(), List.of(new org.java_websocket.protocols.Protocol("")), Protocol.MAX_CLIENT_FRAME)));
            setReuseAddr(true);
            setDaemon(true);
            setConnectionLostTimeout(30);
        }

        @Override
        public void onStart() {
            started.countDown();
        }

        @Override
        public void onOpen(WebSocket socket, ClientHandshake handshake) {
            String address = socket.getRemoteSocketAddress() == null ? "?" : socket.getRemoteSocketAddress().getAddress().getHostAddress();
            if (config.trustProxy() && !handshake.getFieldValue("X-Forwarded-For").isBlank()) {
                // The proxy appends the address it saw; everything before it was sent by the client and proves nothing.
                String forwarded = handshake.getFieldValue("X-Forwarded-For");
                address = forwarded.substring(forwarded.lastIndexOf(',') + 1).trim();
            }
            String household = hash(address);
            String host = Protocol.host(handshake.getFieldValue("Host"));
            Session s = new Session(socket, household, host, now());
            if (!config.publicHost().isEmpty() && !host.equals(Protocol.host(config.publicHost()))) {
                s.reject("host", "Please connect to " + config.publicHost() + ".");
                return;
            }
            long same = sessions.values().stream().filter(o -> o.household.equals(household)).count();
            if (sessions.size() >= config.maxConnections() || same >= config.maxPerAddress()) {
                s.reject("full", "The server is full right now. Please try again later.");
                return;
            }
            sessions.put(socket, s);
        }

        @Override
        public void onClose(WebSocket socket, int code, String reason, boolean remote) {
            Session s = sessions.remove(socket);
            if (s != null) {
                enqueue(() -> disconnected(s));
            }
        }

        @Override
        public void onMessage(WebSocket socket, String text) {
            Session s = sessions.get(socket);
            if (s == null) {
                return;
            }
            if (!s.allow(now())) {
                s.reject("rate", "Too many messages.");
                return;
            }
            ClientMessage message;
            try {
                message = Protocol.decodeClient(text);
            } catch (JsonParseException e) {
                s.reject("format", "The message could not be understood. Is the mod up to date?");
                return;
            }
            enqueue(() -> handle(s, message));
        }

        @Override
        public void onError(WebSocket socket, Exception e) {
            if (socket == null && started.getCount() > 0) {
                startError = e;
                started.countDown();
            } else {
                LOG.debug("Connection error", e);
            }
        }
    }

    static long now() {
        return System.currentTimeMillis();
    }

    /** Clock times must not jump when the system time is adjusted. */
    static long ticks() {
        return System.nanoTime() / 1_000_000;
    }

    private String hash(String address) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update(salt);
            return HexFormat.of().formatHex(sha.digest(address.getBytes(StandardCharsets.UTF_8)), 0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    String newId() {
        byte[] b = new byte[8];
        random.nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    private void enqueue(Runnable task) {
        try {
            logic.execute(() -> guarded(task));
        } catch (RejectedExecutionException e) {
            // shutting down
        }
    }

    private static void guarded(Runnable task) {
        try {
            task.run();
        } catch (RuntimeException e) {
            LOG.error("Unexpected error", e);
        }
    }

    // -------------------------------------------------------------- login

    private void handle(Session s, ClientMessage message) {
        if (!s.socket.isOpen()) {
            return;
        }
        if (message instanceof ClientMessage.Ping p) {
            s.send(new ServerMessage.Pong(p.time()));
            return;
        }
        if (!s.ready) {
            switch (message) {
                case ClientMessage.Hello m -> hello(s, m);
                case ClientMessage.Authenticate m -> authenticate(s);
                default -> s.reject("login", "Please log in first.");
            }
            return;
        }
        switch (message) {
            case ClientMessage.Seek m -> seek(s, m);
            case ClientMessage.CancelSeek m -> cancelSeek(s);
            case ClientMessage.Invite m -> invite(s, m);
            case ClientMessage.AnswerInvite m -> answerInvite(s, m);
            case ClientMessage.CancelInvite m -> closeInvite(m.id(), s, "cancelled");
            case ClientMessage.Move m -> move(s, m);
            case ClientMessage.Resign m -> withOwnGame(s, m.game(), (g, side) -> resign(g, side));
            case ClientMessage.OfferDraw m -> withOwnGame(s, m.game(), (g, side) -> offerDraw(s, g, side));
            case ClientMessage.DeclineDraw m -> withOwnGame(s, m.game(), (g, side) -> declineDraw(g, side));
            case ClientMessage.Abort m -> withOwnGame(s, m.game(), (g, side) -> abort(s, g, side));
            case ClientMessage.Rematch m -> rematch(s, m.game());
            case ClientMessage.React m -> react(s, m);
            case ClientMessage.Watch m -> watch(s, m.game());
            case ClientMessage.Unwatch m -> unwatch(s, m.game());
            case ClientMessage.ListGames m -> listGames(s);
            case ClientMessage.GetLeaderboard m -> leaderboard(s, m.category());
            case ClientMessage.GetProfile m -> profile(s, m.name());
            case ClientMessage.GetHistory m -> history(s, m.name(), m.offset());
            case ClientMessage.GetGame m -> replay(s, m.id());
            case ClientMessage.JoinRoom m -> rooms.join(s, m.key());
            case ClientMessage.LeaveRoom m -> rooms.leave(s);
            case ClientMessage.PutBoard m -> rooms.put(s, m.board());
            case ClientMessage.RemoveBoard m -> rooms.remove(s, m.id());
            case ClientMessage.ShowDemo m -> rooms.demo(s, m.board(), m.demo());
            case ClientMessage.Sit m -> rooms.sit(s, m.board(), m.side());
            case ClientMessage.Ready m -> rooms.ready(s, m.board(), control(m.base(), m.increment()));
            case ClientMessage.Hello m -> s.problem("login", "Already logged in.");
            case ClientMessage.Authenticate m -> s.problem("login", "Already logged in.");
            case ClientMessage.Ping m -> {
            }
        }
    }

    private void hello(Session s, ClientMessage.Hello m) {
        if (m.protocol() != Protocol.VERSION) {
            s.reject("version", "This server speaks another protocol version. Please update the mod.");
            return;
        }
        if (m.name() == null || !m.name().matches("[A-Za-z0-9_]{1,16}") || s.claimedName != null) {
            s.reject("name", "Invalid player name.");
            return;
        }
        s.claimedName = m.name();
        if (m.guest()) {
            if (config.requireAccounts()) {
                s.reject("account", "This server only accepts verified Minecraft accounts.");
                return;
            }
            String name = "~" + m.name();
            for (int i = 2; online.containsKey(key(name)); i++) {
                name = "~" + m.name() + i;
            }
            s.name = name;
            loggedIn(s);
        } else {
            byte[] b = new byte[20];
            random.nextBytes(b);
            s.serverId = HexFormat.of().formatHex(b);
            s.send(new ServerMessage.Challenge(s.serverId));
        }
    }

    private void authenticate(Session s) {
        String id = s.serverId;
        if (id == null) {
            s.reject("login", "Unexpected login step.");
            return;
        }
        s.serverId = null;
        verifier.verify(s.claimedName, Protocol.loginHash(id, s.host)).whenComplete((account, error) -> enqueue(() -> {
            if (!s.socket.isOpen()) {
                return;
            }
            if (account == null) {
                s.reject("auth", "Your Minecraft account could not be verified.");
                return;
            }
            PlayerData p = storage.playerById(account.id());
            if (p == null) {
                p = new PlayerData(account.id(), account.name(), now());
                storage.savePlayer(p);
            } else if (!p.name.equals(account.name())) {
                p.name = account.name();
                storage.savePlayer(p);
            }
            s.account = p;
            s.name = p.name;
            Session old = online.get(key(s.name));
            if (old != null) {
                old.reject("elsewhere", "You logged in from another place.");
                sessions.remove(old.socket);
                disconnected(old);
            }
            loggedIn(s);
        }));
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private void loggedIn(Session s) {
        s.ready = true;
        online.put(key(s.name), s);
        long now = now();
        s.send(new ServerMessage.Welcome(s.name, s.isGuest(), config.name(), online.size(), s.isGuest() ? Map.of() : s.account.info(now)));
        for (LiveGame g : games.values()) {
            for (int side = 0; side < 2; side++) {
                LiveGame.Player p = g.players[side];
                boolean same = p.account != null ? s.account != null && p.account.id.equals(s.account.id)
                        : s.isGuest() && p.session != null && p.name.equals(s.name) && p.session.household.equals(s.household);
                if (!g.isOver() && same) {
                    p.session = s;
                    p.lostAt = -1;
                    s.send(new ServerMessage.Game(g.info(ticks()), side));
                    broadcast(g, new ServerMessage.Presence(g.id, side, true, 0));
                }
            }
        }
    }

    private void disconnected(Session s) {
        if (s.name == null) {
            return;
        }
        online.remove(key(s.name), s);
        matchmaker.remove(s);
        lastReaction.remove(s);
        for (Invite i : List.copyOf(invites.values())) {
            if (i.from() == s || i.to() == s) {
                closeInvite(i.id(), s, "offline");
            }
        }
        rooms.leave(s);
        for (LiveGame g : games.values()) {
            g.watchers.remove(s);
            int side = g.sideOf(s);
            if (side >= 0 && !g.isOver() && g.players[side].lostAt < 0) {
                g.players[side].lostAt = now();
                broadcast(g, new ServerMessage.Presence(g.id, side, false, (int) (RECONNECT_MILLIS / 1000)));
            }
        }
    }

    // --------------------------------------------------------- matchmaking

    /** @return null for values outside the supported range */
    static TimeControl control(int base, int increment) {
        try {
            return new TimeControl(base, increment);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    LiveGame runningGame(Session s) {
        for (LiveGame g : games.values()) {
            if (!g.isOver() && g.sideOf(s) >= 0) {
                return g;
            }
        }
        return null;
    }

    private boolean busy(Session s) {
        if (runningGame(s) != null) {
            s.problem("busy", "Finish your current game first.");
            return true;
        }
        return false;
    }

    private void seek(Session s, ClientMessage.Seek m) {
        TimeControl tc = control(m.base(), m.increment());
        if (tc == null || tc.isUnlimited()) {
            s.problem("control", "Matchmaking needs a time control.");
            return;
        }
        if (busy(s)) {
            return;
        }
        if (m.ranked()) {
            if (s.isGuest()) {
                s.problem("guest", "Ranked games need a verified Minecraft account.");
                return;
            }
            if (!TimeControl.PRESETS.contains(tc)) {
                s.problem("control", "Ranked games use the standard time controls only.");
                return;
            }
            Deque<Long> quick = quickLosses.get(s.account.id);
            if (quick != null && quick.size() >= MAX_QUICK_LOSSES && now() - quick.peekLast() < PENALTY_MILLIS) {
                s.problem("penalty", "You left several ranked games early. Ranked play is available again in "
                        + ((PENALTY_MILLIS - now() + quick.peekLast()) / 60_000 + 1) + " min. Friendly games are always open.");
                return;
            }
        }
        int deviation = s.isGuest() ? 350 : (int) s.account.ladder(tc.category()).current(now()).deviation();
        matchmaker.add(new Matchmaker.Seek(s, tc, m.ranked(), rating(s, tc), deviation, now()));
        sendSeek(s);
        match();
    }

    private void sendSeek(Session s) {
        Matchmaker.Seek k = matchmaker.of(s);
        if (k != null) {
            s.send(new ServerMessage.Seeking(true, k.control().baseSeconds(), k.control().incrementSeconds(), k.ranked(), k.range(now())));
        }
    }

    private void cancelSeek(Session s) {
        if (matchmaker.remove(s)) {
            s.send(new ServerMessage.Seeking(false, 0, 0, false, 0));
        }
    }

    private int rating(Session s, TimeControl tc) {
        return s.isGuest() ? 0 : s.account.ladder(tc.category()).current(now()).rounded();
    }

    private void match() {
        for (Matchmaker.Pair pair : matchmaker.match(now(), this::rankedAllowed)) {
            Session a = pair.a().session();
            Session b = pair.b().session();
            boolean swap = random.nextBoolean();
            a.send(new ServerMessage.Seeking(false, 0, 0, false, 0));
            b.send(new ServerMessage.Seeking(false, 0, 0, false, 0));
            startGame(swap ? b : a, swap ? a : b, pair.a().control(), pair.a().ranked(), null, null);
        }
    }

    /** Rules against boosting: no ranked games within one household or again and again between two players. */
    private boolean rankedAllowed(Session a, Session b) {
        return !a.household.equals(b.household) && rankedToday(a.account.id, b.account.id) < MAX_RANKED_PER_PAIR;
    }

    private static String pairKey(String a, String b) {
        return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
    }

    private int rankedToday(String a, String b) {
        Deque<Long> times = rankedPairs.get(pairKey(a, b));
        if (times == null) {
            return 0;
        }
        while (!times.isEmpty() && now() - times.peekFirst() > DAY) {
            times.removeFirst();
        }
        return times.size();
    }

    // --------------------------------------------------------- invitations

    private void invite(Session s, ClientMessage.Invite m) {
        TimeControl tc = control(m.base(), m.increment());
        Session to = m.to() == null ? null : online.get(key(m.to().trim()));
        if (tc == null) {
            s.problem("control", "This time control is not supported.");
        } else if (to == null) {
            s.problem("offline", "This player is not online.");
        } else if (to == s) {
            s.problem("self", "You cannot invite yourself.");
        } else if (!busy(s)) {
            if (runningGame(to) != null) {
                s.problem("busy", to.name + " is playing right now. You can watch the game under Live Games.");
                return;
            }
            long open = invites.values().stream().filter(i -> i.from() == s).count();
            boolean twice = invites.values().stream().anyMatch(i -> i.from() == s && i.to() == to);
            if (twice || open >= 5) {
                s.problem("invite", twice ? "Your invitation is already waiting for an answer." : "Too many open invitations.");
                return;
            }
            Invite i = new Invite(newId(), s, to, tc, Math.max(0, Math.min(2, m.color())), now() + INVITE_MILLIS);
            invites.put(i.id(), i);
            int theirColor = i.color() == 2 ? 2 : i.color() ^ 1;
            to.send(new ServerMessage.Invited(i.id(), s.name, rating(s, tc), tc.baseSeconds(), tc.incrementSeconds(), theirColor));
            s.send(new ServerMessage.InviteSent(i.id(), to.name, tc.baseSeconds(), tc.incrementSeconds()));
        }
    }

    private void answerInvite(Session s, ClientMessage.AnswerInvite m) {
        Invite i = invites.get(m.id());
        if (i == null || i.to() != s) {
            s.problem("invite", "This invitation is no longer open.");
            return;
        }
        if (!m.accept()) {
            closeInvite(i.id(), s, "declined");
            return;
        }
        if (busy(s)) {
            return;
        }
        if (runningGame(i.from()) != null) {
            closeInvite(i.id(), s, "busy");
            return;
        }
        closeInvite(i.id(), s, "accepted");
        int color = i.color() == 2 ? random.nextInt(2) : i.color();
        startGame(color == 0 ? i.from() : s, color == 0 ? s : i.from(), i.control(), false, null, null);
    }

    private void closeInvite(String id, Session by, String reason) {
        Invite i = invites.get(id);
        if (i != null && (i.from() == by || i.to() == by || by == null)) {
            invites.remove(id);
            i.from().send(new ServerMessage.InviteClosed(id, reason));
            i.to().send(new ServerMessage.InviteClosed(id, reason));
        }
    }

    // --------------------------------------------------------------- games

    LiveGame startGame(Session white, Session black, TimeControl control, boolean ranked, String room, String board) {
        for (Session s : new Session[]{white, black}) {
            if (matchmaker.remove(s)) {
                s.send(new ServerMessage.Seeking(false, 0, 0, false, 0));
            }
            for (Invite i : List.copyOf(invites.values())) {
                if (i.from() == s) {
                    closeInvite(i.id(), s, "busy");
                }
            }
        }
        LiveGame g = new LiveGame(newId(), new LiveGame.Player(white, rating(white, control)), new LiveGame.Player(black, rating(black, control)),
                control, ranked, room, board, ticks());
        games.put(g.id, g);
        ServerMessage.GameInfo info = g.info(ticks());
        white.send(new ServerMessage.Game(info, 0));
        black.send(new ServerMessage.Game(info, 1));
        for (Session s : rooms.members(room)) {
            if (s != white && s != black) {
                s.send(new ServerMessage.Game(info, -1));
            }
        }
        return g;
    }

    /** The running game on a board that was taken away and has come back, or null. */
    LiveGame runningOn(String room, String board) {
        for (LiveGame g : games.values()) {
            if (!g.isOver() && board.equals(g.board) && room.equals(g.room)) {
                return g;
            }
        }
        return null;
    }

    LiveGame game(String id) {
        return id == null ? null : games.get(id);
    }

    private void broadcast(LiveGame g, ServerMessage message) {
        java.util.Set<Session> audience = new java.util.LinkedHashSet<>(g.watchers);
        for (LiveGame.Player p : g.players) {
            audience.add(p.session);
        }
        audience.addAll(rooms.members(g.room));
        for (Session s : audience) {
            s.send(message);
        }
    }

    private interface GameAction {
        void run(LiveGame game, int side);
    }

    private void withOwnGame(Session s, String id, GameAction action) {
        LiveGame g = game(id);
        int side = g == null ? -1 : g.sideOf(s);
        if (side < 0 || g.isOver()) {
            s.problem("game", "This game is not running.");
            return;
        }
        action.run(g, side);
    }

    private void move(Session s, ClientMessage.Move m) {
        withOwnGame(s, m.game(), (g, side) -> {
            long now = ticks();
            if (g.clock.flagged(now)) {
                flag(g);
                return;
            }
            int move = g.game.position().parseUci(m.uci());
            if (m.ply() != g.game.size() || g.game.sideToMove() != side || !g.play(move, now)) {
                // Out of sync or not legal: the client gets the true position back.
                s.send(new ServerMessage.Game(g.info(now), side));
                return;
            }
            broadcast(g, new ServerMessage.Moved(g.id, g.game.size(), m.uci(), g.clocks(now)));
            if (g.isOver()) {
                finished(g);
            }
        });
    }

    private void flag(LiveGame g) {
        int side = g.clock.running();
        g.clock.stop(ticks());
        g.game.flag(side);
        finished(g);
    }

    private void resign(LiveGame g, int side) {
        if (g.game.size() < MIN_PLIES) {
            cancel(g, side);
            return;
        }
        g.game.resign(side);
        if (g.ranked && g.game.size() < 10) {
            quickLoss(g.players[side].account);
        }
        finished(g);
    }

    private void abort(Session s, LiveGame g, int side) {
        if (g.game.size() >= MIN_PLIES) {
            s.problem("abort", "The game has already started. You can resign or offer a draw.");
            return;
        }
        cancel(g, side);
    }

    /** Ends a game that has not really begun; it counts nowhere. */
    private void cancel(LiveGame g, int responsible) {
        g.game.finish(GameResult.ABORTED, EndReason.ABORTED);
        if (g.ranked && responsible >= 0) {
            quickLoss(g.players[responsible].account);
        }
        finished(g);
    }

    private void quickLoss(PlayerData p) {
        Deque<Long> q = quickLosses.computeIfAbsent(p.id, k -> new ArrayDeque<>());
        q.addLast(now());
        while (q.size() > MAX_QUICK_LOSSES || !q.isEmpty() && now() - q.peekFirst() > 6 * 3_600_000L) {
            q.removeFirst();
        }
    }

    private void offerDraw(Session s, LiveGame g, int side) {
        if (g.drawOffer == (side ^ 1)) {
            g.game.finish(GameResult.DRAW, EndReason.AGREEMENT);
            finished(g);
        } else if (g.game.size() < MIN_PLIES || g.game.size() - g.lastDrawOffer[side] < 6) {
            s.problem("draw", "You cannot offer a draw right now.");
        } else {
            g.drawOffer = side;
            g.lastDrawOffer[side] = g.game.size();
            broadcast(g, new ServerMessage.DrawOffered(g.id, side));
        }
    }

    private void declineDraw(LiveGame g, int side) {
        if (g.drawOffer == (side ^ 1)) {
            g.drawOffer = -1;
            broadcast(g, new ServerMessage.DrawDeclined(g.id));
        }
    }

    private void finished(LiveGame g) {
        long now = now();
        g.clock.stop(ticks());
        g.endedAt = now;
        int[] before = null;
        int[] after = null;
        PlayerData white = g.players[0].account;
        PlayerData black = g.players[1].account;
        boolean counts = g.game.result().isDecided();
        // The only place where ratings change: a decided, ranked game between two verified accounts.
        if (g.ranked && counts && white != null && black != null) {
            RatingCategory category = g.control.category();
            PlayerData.Ladder lw = white.ladder(category);
            PlayerData.Ladder lb = black.ladder(category);
            Glicko2.Rating rw = lw.current(now);
            Glicko2.Rating rb = lb.current(now);
            double score = g.game.result().scoreFor(Position.WHITE);
            lw.apply(Glicko2.update(rw, rb, score), score, now);
            lb.apply(Glicko2.update(rb, rw, 1 - score), 1 - score, now);
            before = new int[]{rw.rounded(), rb.rounded()};
            after = new int[]{lw.current(now).rounded(), lb.current(now).rounded()};
            rankedPairs.computeIfAbsent(pairKey(white.id, black.id), k -> new ArrayDeque<>()).addLast(now);
            storage.savePlayer(white);
            storage.savePlayer(black);
            leaderboards.remove(category);
        }
        if (counts) {
            storage.saveGame(new Storage.StoredGame(g.info(ticks()), now, white == null ? null : white.id, black == null ? null : black.id));
        }
        broadcast(g, new ServerMessage.Ended(g.id, g.game.result(), g.game.reason(), g.clocks(ticks()), before, after));
        rooms.gameEnded(g);
    }

    private void rematch(Session s, String id) {
        LiveGame g = game(id);
        int side = g == null ? -1 : g.sideOf(s);
        if (side < 0 || !g.isOver()) {
            s.problem("rematch", "A rematch is no longer possible.");
            return;
        }
        LiveGame.Player opponent = g.players[side ^ 1];
        if (!online.containsValue(opponent.session)) {
            s.problem("offline", opponent.name + " has left.");
            return;
        }
        if (busy(s) || runningGame(opponent.session) != null) {
            return;
        }
        if (g.ranked && rankedToday(g.players[0].account.id, g.players[1].account.id) >= MAX_RANKED_PER_PAIR) {
            s.problem("rematch", "You two have played " + MAX_RANKED_PER_PAIR + " ranked games today. Friendly games are unlimited.");
            return;
        }
        if (g.rematchOffer == (side ^ 1)) {
            g.rematchOffer = 2;
            LiveGame next = startGame(g.players[1].session, g.players[0].session, g.control, g.ranked, g.room, g.board);
            rooms.gameStarted(next);
        } else if (g.rematchOffer < 0) {
            g.rematchOffer = side;
            broadcast(g, new ServerMessage.RematchOffered(g.id, side));
        }
    }

    private void react(Session s, ClientMessage.React m) {
        LiveGame g = game(m.game());
        Long last = lastReaction.get(s);
        if (g == null || g.sideOf(s) < 0 || m.phrase() < 0 || m.phrase() >= Reactions.PHRASES.size() || last != null && now() - last < 2000) {
            return;
        }
        lastReaction.put(s, now());
        broadcast(g, new ServerMessage.Reacted(g.id, g.sideOf(s), m.phrase()));
    }

    // ---------------------------------------------------------- spectating

    private void watch(Session s, String id) {
        LiveGame g = game(id);
        if (g == null) {
            s.problem("game", "This game is over.");
            return;
        }
        if (g.sideOf(s) < 0) {
            g.watchers.add(s);
        }
        s.send(new ServerMessage.Game(g.info(ticks()), g.sideOf(s)));
    }

    private void unwatch(Session s, String id) {
        LiveGame g = game(id);
        if (g != null) {
            g.watchers.remove(s);
        }
    }

    private void listGames(Session s) {
        long now = ticks();
        List<ServerMessage.GameInfo> out = new ArrayList<>();
        games.values().stream().filter(g -> !g.isOver() && g.game.size() > 0)
                .sorted((a, b) -> b.players[0].rating + b.players[1].rating - a.players[0].rating - a.players[1].rating)
                .limit(40).forEach(g -> out.add(g.info(now)));
        s.send(new ServerMessage.Games(out));
    }

    // ------------------------------------------------------------ profiles

    private void leaderboard(Session s, RatingCategory category) {
        if (category == null) {
            return;
        }
        long now = now();
        CachedBoard cached = leaderboards.get(category);
        if (cached == null || now - cached.time() > 30_000) {
            List<PlayerData> order = new ArrayList<>();
            for (PlayerData p : storage.players()) {
                PlayerData.Ladder l = p.ladders.get(category);
                if (l != null && l.games() >= 5 && !l.current(now).isProvisional()) {
                    order.add(p);
                }
            }
            order.sort((a, b) -> Double.compare(b.ladder(category).rating, a.ladder(category).rating));
            cached = new CachedBoard(now, order);
            leaderboards.put(category, cached);
        }
        List<ServerMessage.Rank> top = new ArrayList<>();
        ServerMessage.Rank own = null;
        for (int i = 0; i < cached.order().size(); i++) {
            PlayerData p = cached.order().get(i);
            if (i < 100 || p == s.account) {
                ServerMessage.Rank r = new ServerMessage.Rank(i + 1, p.name, (int) Math.round(p.ladder(category).rating), p.ladder(category).games());
                if (i < 100) {
                    top.add(r);
                }
                own = p == s.account ? r : own;
            }
        }
        s.send(new ServerMessage.Leaderboard(category, top, own));
    }

    private PlayerData find(Session s, String name) {
        PlayerData p = name == null || name.length() > 20 ? null : storage.playerByName(name.trim());
        if (p == null) {
            s.problem("player", "There is no player with this name on the server.");
        }
        return p;
    }

    private void profile(Session s, String name) {
        PlayerData p = find(s, name);
        if (p != null) {
            s.send(new ServerMessage.Profile(p.name, p.since, p.info(now()), storage.history(p.id, 0, 10)));
        }
    }

    private void history(Session s, String name, int offset) {
        PlayerData p = find(s, name);
        if (p != null) {
            s.send(new ServerMessage.History(p.name, Math.max(0, offset), storage.gameCount(p.id), storage.history(p.id, offset, 30)));
        }
    }

    private void replay(Session s, String id) {
        Storage.StoredGame g = id == null ? null : storage.game(id);
        if (g == null) {
            s.problem("game", "This game was not found.");
        } else {
            s.send(new ServerMessage.Replay(g.game(), g.time()));
        }
    }

    // ---------------------------------------------------------------- time

    private void tick() {
        long now = now();
        long ticks = ticks();
        for (Session s : sessions.values()) {
            if (!s.ready && now - s.connectedAt > LOGIN_MILLIS) {
                s.reject("timeout", "Login took too long.");
            }
        }
        for (Invite i : List.copyOf(invites.values())) {
            if (now > i.expires()) {
                closeInvite(i.id(), null, "expired");
            }
        }
        for (LiveGame g : List.copyOf(games.values())) {
            tick(g, now, ticks);
        }
        if (now - lastMatching >= 1000) {
            lastMatching = now;
            match();
            for (Matchmaker.Seek k : matchmaker.waiting()) {
                if ((now - k.since()) / 1000 % 5 == 4) {
                    sendSeek(k.session());
                }
            }
        }
        if (now - lastAnnouncement >= 5000) {
            int running = (int) games.values().stream().filter(g -> !g.isOver()).count();
            if (online.size() != announcedPlayers || running != announcedGames) {
                announcedPlayers = online.size();
                announcedGames = running;
                for (Session s : online.values()) {
                    s.send(new ServerMessage.Online(announcedPlayers, announcedGames));
                }
            }
            lastAnnouncement = now;
        }
    }

    private void tick(LiveGame g, long now, long ticks) {
        if (g.isOver()) {
            if (now - g.endedAt > KEEP_FINISHED_MILLIS) {
                games.remove(g.id);
            }
            return;
        }
        if (g.clock.flagged(ticks)) {
            flag(g);
            return;
        }
        long idle = ticks - g.turnStarted;
        if (g.game.size() < MIN_PLIES && !g.control.isUnlimited() && idle > FIRST_MOVE_MILLIS * (g.board != null ? 4 : 1) || idle > STALE_MILLIS) {
            cancel(g, g.game.sideToMove());
            return;
        }
        boolean[] gone = new boolean[2];
        for (int side = 0; side < 2; side++) {
            gone[side] = g.players[side].lostAt >= 0 && now - g.players[side].lostAt > RECONNECT_MILLIS;
        }
        if (gone[0] && gone[1] || (gone[0] || gone[1]) && g.game.size() < MIN_PLIES) {
            cancel(g, gone[0] && gone[1] ? -1 : gone[0] ? 0 : 1);
        } else if (gone[0] || gone[1]) {
            g.game.finish(GameResult.winFor(gone[0] ? 1 : 0), EndReason.ABANDONED);
            finished(g);
        }
    }
}
