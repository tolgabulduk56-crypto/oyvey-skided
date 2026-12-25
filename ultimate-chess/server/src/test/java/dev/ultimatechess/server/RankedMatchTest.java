package dev.ultimatechess.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.RatingCategory;
import dev.ultimatechess.core.protocol.ClientMessage;
import dev.ultimatechess.core.protocol.Protocol;
import dev.ultimatechess.core.protocol.ServerMessage;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.file.Path;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Matchmaking, rating updates and the limit per pair; every client pretends to come from its own address. */
class RankedMatchTest {
    @TempDir
    Path dir;

    private static final class Raw implements WebSocket.Listener {
        final BlockingQueue<ServerMessage> inbox = new LinkedBlockingQueue<>();
        final StringBuilder text = new StringBuilder();
        WebSocket socket;

        Raw(int port, String name, String address) throws Exception {
            socket = HttpClient.newHttpClient().newWebSocketBuilder().header("X-Forwarded-For", address)
                    .buildAsync(URI.create("ws://127.0.0.1:" + port), this).get(5, TimeUnit.SECONDS);
            send(new ClientMessage.Hello(Protocol.VERSION, "test", name, false));
            await(ServerMessage.Challenge.class);
            send(new ClientMessage.Authenticate());
            await(ServerMessage.Welcome.class);
        }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            text.append(data);
            if (last) {
                inbox.add(Protocol.decodeServer(text.toString()));
                text.setLength(0);
            }
            ws.request(1);
            return null;
        }

        void send(ClientMessage m) throws Exception {
            socket.sendText(Protocol.encode(m), true).get(5, TimeUnit.SECONDS);
        }

        <T extends ServerMessage> T await(Class<T> type) throws Exception {
            long end = System.nanoTime() + 6_000_000_000L;
            while (System.nanoTime() < end) {
                ServerMessage m = inbox.poll(100, TimeUnit.MILLISECONDS);
                if (type.isInstance(m)) {
                    return type.cast(m);
                }
            }
            throw new AssertionError("No " + type.getSimpleName() + " arrived");
        }
    }

    @Test
    void rankedGamesChangeBothRatingsAndPairsAreLimited() throws Exception {
        ServerConfig config = new ServerConfig("Test", "127.0.0.1", 0, dir, true, true, 50, 2, 0, "");
        try (ChessServer server = new ChessServer(config, new FileStorage(dir),
                (name, id) -> CompletableFuture.completedFuture(new AccountVerifier.Account("id-" + name, name)))) {
            server.start();
            Raw a = new Raw(server.port(), "Alice", "10.0.0.1");
            Raw b = new Raw(server.port(), "Bob", "10.0.0.2");
            int rating = 1200;
            String last = null;
            for (int round = 0; round < 3; round++) {
                if (last == null) {
                    a.send(new ClientMessage.Seek(300, 0, true));
                    b.send(new ClientMessage.Seek(300, 0, true));
                } else {
                    a.send(new ClientMessage.Rematch(last));
                    b.await(ServerMessage.RematchOffered.class);
                    b.send(new ClientMessage.Rematch(last));
                }
                ServerMessage.Game ga = a.await(ServerMessage.Game.class);
                last = ga.game().id();
                b.await(ServerMessage.Game.class);
                assertTrue(ga.game().ranked());
                Raw white = ga.side() == 0 ? a : b;
                Raw black = ga.side() == 0 ? b : a;
                String[] moves = {"e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "a7a6", "b5a4", "g8f6", "e1g1", "f8e7"};
                for (int i = 0; i < moves.length; i++) {
                    (i % 2 == 0 ? white : black).send(new ClientMessage.Move(ga.game().id(), i, moves[i]));
                    white.await(ServerMessage.Moved.class);
                    black.await(ServerMessage.Moved.class);
                }
                b.send(new ClientMessage.Resign(ga.game().id()));
                ServerMessage.Ended end = a.await(ServerMessage.Ended.class);
                b.await(ServerMessage.Ended.class);
                assertEquals(EndReason.RESIGNATION, end.reason());
                assertNotNull(end.after());
                int side = ga.side();
                assertEquals(rating, end.before()[side]);
                assertTrue(end.after()[side] > end.before()[side], "the winner gains");
                assertTrue(end.after()[side ^ 1] < end.before()[side ^ 1], "the loser drops");
                rating = end.after()[side];
            }
            a.send(new ClientMessage.Rematch(last));
            assertEquals("rematch", a.await(ServerMessage.Problem.class).code(), "no fourth ranked game on the same day");

            a.send(new ClientMessage.GetProfile("alice"));
            ServerMessage.Profile p = a.await(ServerMessage.Profile.class);
            assertEquals(rating, p.ratings().get(RatingCategory.BLITZ).rating());
            assertEquals(3, p.ratings().get(RatingCategory.BLITZ).wins());
            assertEquals(3, p.ratings().get(RatingCategory.BLITZ).history().size());
            assertEquals(0, p.ratings().get(RatingCategory.BULLET).games(), "categories are independent");
            a.send(new ClientMessage.GetLeaderboard(RatingCategory.BLITZ));
            assertTrue(a.await(ServerMessage.Leaderboard.class).top().isEmpty(), "provisional ratings are not listed");
        }
    }
}
