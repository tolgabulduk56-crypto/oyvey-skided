package dev.ultimatechess.server;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.RatingCategory;
import dev.ultimatechess.core.protocol.BoardInfo;
import dev.ultimatechess.core.protocol.ClientMessage;
import dev.ultimatechess.core.protocol.Protocol;
import dev.ultimatechess.core.protocol.ServerConnection;
import dev.ultimatechess.core.protocol.ServerMessage;
import dev.ultimatechess.core.protocol.WorldRoom;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Drives a real server over real sockets with the client the mod uses. */
class ChessServerTest {
    @TempDir
    Path dir;
    private ChessServer server;
    private final List<Client> clients = new ArrayList<>();
    private int address;

    /** Accepts every account; the id is derived from the name. */
    private static final AccountVerifier TRUSTING = (name, id) ->
            CompletableFuture.completedFuture(name.startsWith("Fake") ? null : new AccountVerifier.Account("id-" + name.toLowerCase(), name));

    @BeforeEach
    void start() throws IOException {
        // trustProxy lets the test give every client its own address
        ServerConfig config = new ServerConfig("Test", "127.0.0.1", 0, dir, false, false, 50, 50, 0, "");
        server = new ChessServer(config, new FileStorage(dir), TRUSTING);
        server.start();
    }

    @AfterEach
    void stop() {
        clients.forEach(c -> c.connection.close());
        server.close();
    }

    private final class Client implements ServerConnection.Listener {
        final BlockingQueue<ServerMessage> inbox = new LinkedBlockingQueue<>();
        final CompletableFuture<Void> open = new CompletableFuture<>();
        final CompletableFuture<String> closed = new CompletableFuture<>();
        final ServerConnection connection = new ServerConnection(this);

        @Override
        public void onOpen() {
            open.complete(null);
        }

        @Override
        public void onMessage(ServerMessage message) {
            inbox.add(message);
        }

        @Override
        public void onClosed(String reason) {
            closed.complete(reason);
            open.completeExceptionally(new IOException(reason));
        }

        void send(ClientMessage m) {
            connection.send(m);
        }

        <T extends ServerMessage> T await(Class<T> type, Predicate<T> filter) throws Exception {
            long end = System.nanoTime() + 5_000_000_000L;
            while (System.nanoTime() < end) {
                ServerMessage m = inbox.poll(100, TimeUnit.MILLISECONDS);
                if (type.isInstance(m) && filter.test(type.cast(m))) {
                    return type.cast(m);
                }
            }
            throw new AssertionError("No " + type.getSimpleName() + " arrived");
        }

        <T extends ServerMessage> T await(Class<T> type) throws Exception {
            return await(type, m -> true);
        }
    }

    private Client connect(String name, boolean guest) throws Exception {
        Client c = new Client();
        clients.add(c);
        c.connection.connect(URI.create("ws://127.0.0.1:" + server.port()));
        c.open.get(5, TimeUnit.SECONDS);
        c.send(new ClientMessage.Hello(Protocol.VERSION, "test", name, guest));
        if (!guest) {
            c.await(ServerMessage.Challenge.class);
            c.send(new ClientMessage.Authenticate());
        }
        return c;
    }

    private Client login(String name) throws Exception {
        Client c = connect(name, false);
        assertEquals(name, c.await(ServerMessage.Welcome.class).name());
        return c;
    }

    private static void play(ServerMessage.GameInfo g, Client white, Client black, String... moves) throws Exception {
        for (int i = 0; i < moves.length; i++) {
            Client mover = i % 2 == 0 ? white : black;
            mover.send(new ClientMessage.Move(g.id(), i, moves[i]));
            int ply = i + 1;
            white.await(ServerMessage.Moved.class, m -> m.ply() == ply);
            black.await(ServerMessage.Moved.class, m -> m.ply() == ply);
        }
    }

    @Test
    void friendlyInvitationNeverTouchesRatings() throws Exception {
        Client a = login("Alice");
        Client b = login("Bob");
        a.send(new ClientMessage.Invite("bob", 300, 3, 0));
        ServerMessage.Invited inv = b.await(ServerMessage.Invited.class);
        assertEquals("Alice", inv.from());
        assertEquals(1, inv.color());
        b.send(new ClientMessage.AnswerInvite(inv.id(), true));
        ServerMessage.Game ga = a.await(ServerMessage.Game.class);
        ServerMessage.Game gb = b.await(ServerMessage.Game.class);
        assertEquals(0, ga.side());
        assertEquals(1, gb.side());
        assertFalse(ga.game().ranked());

        // moves out of turn and illegal moves are answered with the true position
        b.send(new ClientMessage.Move(ga.game().id(), 0, "e7e5"));
        assertEquals("", b.await(ServerMessage.Game.class).game().moves());
        a.send(new ClientMessage.Move(ga.game().id(), 0, "e2e5"));
        assertEquals("", a.await(ServerMessage.Game.class).game().moves());

        play(ga.game(), a, b, "f2f3", "e7e5", "g2g4", "d8h4");
        ServerMessage.Ended end = a.await(ServerMessage.Ended.class);
        assertEquals(GameResult.BLACK_WINS, end.result());
        assertEquals(EndReason.CHECKMATE, end.reason());
        assertNull(end.before());
        assertNull(end.after());

        a.send(new ClientMessage.GetProfile("Bob"));
        ServerMessage.Profile p = a.await(ServerMessage.Profile.class);
        for (RatingCategory c : RatingCategory.values()) {
            assertEquals(1200, p.ratings().get(c).rating());
            assertEquals(0, p.ratings().get(c).games());
        }
        assertEquals(1, p.recent().size());
        assertFalse(p.recent().get(0).ranked());

        a.send(new ClientMessage.Rematch(ga.game().id()));
        b.await(ServerMessage.RematchOffered.class);
        b.send(new ClientMessage.Rematch(ga.game().id()));
        assertEquals(1, a.await(ServerMessage.Game.class).side(), "colors are swapped in a rematch");
    }

    @Test
    void guestsAreMarkedAndKeptOutOfRankedGames() throws Exception {
        Client g = connect("Alice", true);
        assertEquals("~Alice", g.await(ServerMessage.Welcome.class).name());
        g.send(new ClientMessage.Seek(300, 0, true));
        assertEquals("guest", g.await(ServerMessage.Problem.class).code());
        Client h = connect("Alice", true);
        assertEquals("~Alice2", h.await(ServerMessage.Welcome.class).name());
        g.send(new ClientMessage.Seek(300, 0, false));
        h.send(new ClientMessage.Seek(300, 0, false));
        assertEquals(g.await(ServerMessage.Game.class).game().id(), h.await(ServerMessage.Game.class).game().id());

        Client fake = connect("FakeNotch", false);
        assertEquals("auth", fake.await(ServerMessage.Problem.class).code());
        fake.closed.get(5, TimeUnit.SECONDS);
    }

    @Test
    void rankedGamesAreNotPossibleWithinOneHousehold() throws Exception {
        Client a = login("Alice");
        Client b = login("Bob");
        a.send(new ClientMessage.Seek(300, 0, true));
        b.send(new ClientMessage.Seek(300, 0, true));
        a.await(ServerMessage.Seeking.class);
        b.await(ServerMessage.Seeking.class);
        Thread.sleep(1500);
        assertTrue(a.inbox.stream().noneMatch(m -> m instanceof ServerMessage.Game));
        a.send(new ClientMessage.Seek(123, 7, true));
        assertEquals("control", a.await(ServerMessage.Problem.class).code());
        a.send(new ClientMessage.CancelSeek());
        assertFalse(a.await(ServerMessage.Seeking.class, s -> !s.searching()).searching());
    }

    @Test
    void spectatorsReconnectsAndDraws() throws Exception {
        Client a = login("Alice");
        Client b = login("Bob");
        Client w = login("Watcher");
        a.send(new ClientMessage.Invite("Bob", 600, 0, 0));
        b.send(new ClientMessage.AnswerInvite(b.await(ServerMessage.Invited.class).id(), true));
        ServerMessage.GameInfo g = a.await(ServerMessage.Game.class).game();
        b.await(ServerMessage.Game.class);
        play(g, a, b, "e2e4", "e7e5");
        w.send(new ClientMessage.ListGames());
        assertEquals(1, w.await(ServerMessage.Games.class).games().size());
        w.send(new ClientMessage.Watch(g.id()));
        ServerMessage.Game seen = w.await(ServerMessage.Game.class);
        assertEquals(-1, seen.side());
        assertEquals("e2e4 e7e5", seen.game().moves());
        w.send(new ClientMessage.Move(g.id(), 2, "g1f3"));
        assertEquals("game", w.await(ServerMessage.Problem.class).code());

        b.connection.close();
        assertFalse(a.await(ServerMessage.Presence.class).connected());
        Client b2 = login("Bob");
        assertEquals("e2e4 e7e5", b2.await(ServerMessage.Game.class).game().moves());
        assertTrue(a.await(ServerMessage.Presence.class).connected());

        a.send(new ClientMessage.OfferDraw(g.id()));
        b2.await(ServerMessage.DrawOffered.class);
        b2.send(new ClientMessage.OfferDraw(g.id()));
        assertEquals(EndReason.AGREEMENT, w.await(ServerMessage.Ended.class).reason());
        a.send(new ClientMessage.GetGame(g.id()));
        assertEquals("e2e4 e7e5", a.await(ServerMessage.Replay.class).game().moves());
    }

    @Test
    void sharedBoardsInAWorld() throws Exception {
        String room = WorldRoom.key(7, "minecraft:overworld");
        Client a = login("Alice");
        Client b = login("Bob");
        a.send(new ClientMessage.JoinRoom(room));
        a.await(ServerMessage.Room.class);
        BoardInfo board = new BoardInfo("0011aabb", "Mallory", "wood", 10, 64, -3, 90, 2, "", null, null, null, -1, null);
        a.send(new ClientMessage.PutBoard(board));
        assertEquals("Alice", a.await(ServerMessage.Board.class).board().owner(), "the owner cannot be forged");
        b.send(new ClientMessage.JoinRoom(room));
        assertEquals(1, b.await(ServerMessage.Room.class).boards().size());
        b.send(new ClientMessage.RemoveBoard("0011aabb"));
        BoardInfo.Demo demo = new BoardInfo.Demo("Alice", "Tal AI", null, "e2e4 e7e5", "White to move");
        b.send(new ClientMessage.ShowDemo("0011aabb", demo));
        a.send(new ClientMessage.ShowDemo("0011aabb", new BoardInfo.Demo("Alice", "x", null, "<script>", "")));
        a.send(new ClientMessage.ShowDemo("0011aabb", demo));
        assertEquals("Tal AI", b.await(ServerMessage.Board.class).board().demo().black(), "only the owner shows valid games");
        a.send(new ClientMessage.Sit("0011aabb", 0));
        b.await(ServerMessage.Board.class, m -> "Alice".equals(m.board().seats()[0]));
        b.send(new ClientMessage.Sit("0011aabb", 0));
        assertEquals("board", b.await(ServerMessage.Problem.class).code());
        b.send(new ClientMessage.Sit("0011aabb", 1));
        a.await(ServerMessage.Board.class, m -> "Bob".equals(m.board().seats()[1]));
        Client c = login("Carl");
        c.send(new ClientMessage.JoinRoom(room));
        a.send(new ClientMessage.Ready("0011aabb", 180, 2));
        assertEquals("180+2", b.await(ServerMessage.Board.class, m -> m.board().offer() != null).board().offer());
        b.send(new ClientMessage.Ready("0011aabb", 180, 2));
        ServerMessage.Game ga = a.await(ServerMessage.Game.class);
        assertEquals("0011aabb", ga.game().board());
        assertEquals(1, b.await(ServerMessage.Game.class).side());
        assertEquals(-1, c.await(ServerMessage.Game.class).side(), "bystanders watch automatically");
        a.send(new ClientMessage.Move(ga.game().id(), 0, "d2d4"));
        assertEquals("d2d4", c.await(ServerMessage.Moved.class).uci());
        a.connection.close();
        c.await(ServerMessage.BoardRemoved.class);
        // The owner returns with the board, and the game is still on it.
        Client again = login("Alice");
        assertEquals("d2d4", again.await(ServerMessage.Game.class).game().moves());
        again.send(new ClientMessage.JoinRoom(room));
        again.send(new ClientMessage.PutBoard(board));
        BoardInfo back = c.await(ServerMessage.Board.class).board();
        assertEquals(ga.game().id(), back.game());
        assertArrayEquals(new String[]{"Alice", "Bob"}, back.seats());
        assertNull(back.demo());
    }

    @Test
    void loginProofIsBoundToThisServer() throws Exception {
        assertEquals("chess.example.com", Protocol.host("Chess.Example.com:443"));
        assertEquals("[::1]", Protocol.host("[::1]:27960"));
        CompletableFuture<String> seen = new CompletableFuture<>();
        ServerConfig config = new ServerConfig("Bound", "127.0.0.1", 0, dir.resolve("bound"), true, false, 50, 50, 0, "localhost");
        try (ChessServer bound = new ChessServer(config, new FileStorage(dir.resolve("bound")), (name, id) -> {
            seen.complete(id);
            return TRUSTING.verify(name, id);
        })) {
            bound.start();
            Client wrong = new Client();
            clients.add(wrong);
            wrong.connection.connect(URI.create("ws://127.0.0.1:" + bound.port()));
            assertEquals("host", wrong.await(ServerMessage.Problem.class).code());
            Client right = new Client();
            clients.add(right);
            right.connection.connect(URI.create("ws://localhost:" + bound.port()));
            right.open.get(5, TimeUnit.SECONDS);
            right.send(new ClientMessage.Hello(Protocol.VERSION, "test", "Alice", false));
            String challenge = right.await(ServerMessage.Challenge.class).serverId();
            right.send(new ClientMessage.Authenticate());
            right.await(ServerMessage.Welcome.class);
            String proof = seen.get(5, TimeUnit.SECONDS);
            assertEquals(Protocol.loginHash(challenge, "localhost"), proof);
            assertFalse(proof.equals(Protocol.loginHash(challenge, "evil.example")));
        }
    }

    @Test
    void rejectsFloodsAndNonsense() throws Exception {
        Client a = connect("Alice", true);
        a.await(ServerMessage.Welcome.class);
        for (int i = 0; i < 200; i++) {
            a.send(new ClientMessage.ListGames());
        }
        assertNotNull(a.closed.get(5, TimeUnit.SECONDS));
        Client b = new Client();
        clients.add(b);
        b.connection.connect(URI.create("ws://127.0.0.1:" + server.port()));
        b.open.get(5, TimeUnit.SECONDS);
        b.send(new ClientMessage.Seek(60, 0, false));
        assertEquals("login", b.await(ServerMessage.Problem.class).code());
    }

    @Test
    void addressParsing() {
        assertEquals("wss://chess.example.com", ServerConnection.parseAddress("chess.example.com", 27960).toString());
        assertEquals("ws://192.168.1.5:27960", ServerConnection.parseAddress("192.168.1.5", 27960).toString());
        assertEquals("ws://localhost:5000", ServerConnection.parseAddress("localhost:5000", 27960).toString());
        assertArrayEquals(new Object[]{"wss", 443}, new Object[]{ServerConnection.parseAddress("wss://a.b:443/x", 1).getScheme(), 443});
    }
}
