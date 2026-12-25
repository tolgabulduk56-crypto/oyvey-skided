package dev.ultimatechess.core.chesscom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.library.GameRecord;
import dev.ultimatechess.core.puzzles.Puzzle;
import dev.ultimatechess.core.puzzles.PuzzleAttempt;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs against a local stand-in with answers in the documented format. */
class ChessComClientTest {
    private HttpServer server;
    private ChessComClient client;
    private final Map<String, String> answers = new ConcurrentHashMap<>();
    private final AtomicInteger requests = new AtomicInteger();
    private volatile int failWith;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", ex -> {
            requests.incrementAndGet();
            String body = answers.get(ex.getRequestURI().getPath());
            int status = failWith != 0 ? failWith : body == null ? 404 : 200;
            byte[] bytes = (body == null ? "{}" : body).getBytes(StandardCharsets.UTF_8);
            if (status == 429) {
                ex.getResponseHeaders().add("Retry-After", "30");
            }
            ex.getResponseHeaders().add("ETag", "\"x\"");
            ex.sendResponseHeaders(status, bytes.length);
            ex.getResponseBody().write(bytes);
            ex.close();
        });
        server.start();
        client = new ChessComClient("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterEach
    void stop() {
        client.close();
        server.stop(0);
    }

    @Test
    void readsProfileStatsGamesAndPuzzle() throws Exception {
        answers.put("/pub/player/erik", "{\"username\":\"erik\",\"name\":\"Erik\",\"url\":\"https://www.chess.com/member/erik\",\"joined\":1178556600,\"last_online\":1500661803,\"status\":\"staff\",\"followers\":17}");
        answers.put("/pub/player/erik/stats", "{\"chess_blitz\":{\"last\":{\"rating\":1700,\"date\":1,\"rd\":45},\"best\":{\"rating\":1800,\"date\":1,\"game\":\"x\"},\"record\":{\"win\":10,\"loss\":4,\"draw\":2}},\"tactics\":{\"highest\":{\"rating\":2100,\"date\":1}}}");
        answers.put("/pub/player/erik/games", "{\"games\":[{\"url\":\"https://www.chess.com/game/daily/1\",\"move_by\":1509810789,\"fen\":\"rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1\",\"pgn\":\"[White \\\"Erik\\\"]\\n[Black \\\"Somebody else\\\"]\\n\\n1. e4 *\",\"turn\":\"black\",\"time_control\":\"1/86400\",\"rules\":\"chess\",\"white\":\"https://api.chess.com/pub/player/erik\",\"black\":\"https://api.chess.com/pub/player/bob\"}]}");
        answers.put("/pub/player/erik/games/archives", "{\"archives\":[\"https://api.chess.com/pub/player/erik/games/2009/10\",\"https://api.chess.com/pub/player/erik/games/2009/11\"]}");
        answers.put("/pub/player/erik/games/2009/11", "{\"games\":[{\"url\":\"https://www.chess.com/game/live/5\",\"end_time\":1254438881,\"rules\":\"chess\",\"pgn\":\"[Event \\\"Live Chess\\\"]\\n[White \\\"Erik\\\"]\\n[Black \\\"Bob\\\"]\\n[Result \\\"1-0\\\"]\\n[TimeControl \\\"180\\\"]\\n[Termination \\\"Erik won by resignation\\\"]\\n\\n1. e4 {[%clk 0:02:59.1]} 1... e5 {[%clk 0:02:58]} 2. Nf3 1-0\"},{\"url\":\"u\",\"rules\":\"chess960\",\"pgn\":\"x\"}]}");
        answers.put("/pub/puzzle", "{\"title\":\"Back Rank\",\"publish_time\":1700000000,\"fen\":\"6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1\",\"pgn\":\"[SetUp \\\"1\\\"]\\n[FEN \\\"6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1\\\"]\\n\\n1. Rd8# *\"}");

        assertEquals("erik", client.player(" Erik ").get().username());
        List<ChessComClient.Stat> stats = client.stats("erik").get();
        assertEquals(new ChessComClient.Stat("Blitz", 1700, 1800, 10, 4, 2), stats.get(0));
        ChessComClient.OngoingGame daily = client.ongoing("erik").get().get(0);
        assertEquals("Erik", daily.white());
        assertEquals("bob", daily.black());
        assertEquals(Position.BLACK, daily.turn());
        assertEquals(1, daily.toGame().size());
        assertEquals(List.of("2009/11", "2009/10"), client.archives("erik").get());
        List<GameRecord> games = client.games("erik", "2009/11").get();
        assertEquals(1, games.size());
        assertEquals(1, games.get(0).outcome());
        assertEquals("by resignation", games.get(0).reason().text());
        assertEquals("https://www.chess.com/game/live/5", games.get(0).link());
        Puzzle puzzle = client.dailyPuzzle().get();
        PuzzleAttempt a = new PuzzleAttempt(puzzle);
        assertEquals(PuzzleAttempt.Step.SOLVED, a.play(a.expected()));

        int before = requests.get();
        client.stats("erik").get();
        assertEquals(before, requests.get(), "a repeated question is answered from the cache");
    }

    @Test
    void explainsErrorsAndBacksOff() {
        ExecutionException missing = assertThrows(ExecutionException.class, () -> client.player("nobody").get());
        assertTrue(missing.getCause().getMessage().contains("no data"));
        assertThrows(ExecutionException.class, () -> client.player("../../etc").get());
        failWith = 429;
        ExecutionException limited = assertThrows(ExecutionException.class, () -> client.player("erik").get());
        assertTrue(limited.getCause().getMessage().contains("slow down"), limited.getCause().getMessage());
        int count = requests.get();
        assertThrows(ExecutionException.class, () -> client.player("other").get());
        assertEquals(count, requests.get(), "no request is sent while blocked");
    }
}
