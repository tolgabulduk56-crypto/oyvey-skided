package dev.ultimatechess.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;
import dev.ultimatechess.client.Chess;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chesscom.ChessComClient;
import dev.ultimatechess.core.library.GameRecord;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Stand-in for Chess.com's Published Data API: invented games of one player in the documented format. */
final class FakeChessCom implements AutoCloseable {
    static final String USER = "minecraft_magnate";
    private static final String BASE = "/pub/player/" + USER;

    private final HttpServer server;
    private final Map<String, String> answers = new ConcurrentHashMap<>();
    private final List<GameRecord> games;
    private int published;

    /** @param games finished games, newest first; the newest one is held back for {@link #publishNext()} */
    FakeChessCom(List<GameRecord> games) {
        this.games = games;
        this.published = games.size() - 1;
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/", ex -> {
            String body = answers.get(ex.getRequestURI().getPath());
            byte[] bytes = (body == null ? "{\"code\":0,\"message\":\"not found\"}" : body).getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(body == null ? 404 : 200, bytes.length);
            ex.getResponseBody().write(bytes);
            ex.close();
        });
        server.start();
        JsonObject player = new JsonObject();
        player.addProperty("username", "Minecraft_Magnate");
        player.addProperty("name", "Test Player");
        player.addProperty("url", "https://www.chess.com/member/" + USER);
        player.addProperty("joined", 1560000000L);
        player.addProperty("last_online", 1760000000L);
        player.addProperty("status", "basic");
        player.addProperty("followers", 12);
        answers.put(BASE, player.toString());
        JsonObject stats = new JsonObject();
        stats.add("chess_bullet", stat(1102, 1190, 210, 230, 14));
        stats.add("chess_blitz", stat(1284, 1351, 1204, 1119, 96));
        stats.add("chess_rapid", stat(1417, 1433, 402, 351, 41));
        stats.add("chess_daily", stat(1365, 1402, 38, 30, 6));
        JsonObject tactics = new JsonObject();
        JsonObject highest = new JsonObject();
        highest.addProperty("rating", 2087);
        tactics.add("highest", highest);
        stats.add("tactics", tactics);
        answers.put(BASE + "/stats", stats.toString());
        JsonArray archives = new JsonArray();
        archives.add("https://api.chess.com" + BASE + "/games/2025/10");
        archives.add("https://api.chess.com" + BASE + "/games/2025/11");
        JsonObject a = new JsonObject();
        a.add("archives", archives);
        answers.put(BASE + "/games/archives", a.toString());
        answers.put(BASE + "/games/2025/10", month(games.subList(games.size() - 5, games.size())));
        publish();
        daily("e2e4", "c7c5", "g1f3", "d7d6");
    }

    private static JsonObject stat(int now, int best, int win, int loss, int draw) {
        JsonObject s = new JsonObject();
        JsonObject last = new JsonObject();
        last.addProperty("rating", now);
        JsonObject b = new JsonObject();
        b.addProperty("rating", best);
        JsonObject r = new JsonObject();
        r.addProperty("win", win);
        r.addProperty("loss", loss);
        r.addProperty("draw", draw);
        s.add("last", last);
        s.add("best", b);
        s.add("record", r);
        return s;
    }

    /** Puts the player and clock times into a game, as Chess.com does. */
    private static String pgn(GameRecord g, int number) {
        ChessGame game = g.toGame();
        StringBuilder moves = new StringBuilder();
        double[] left = {180, 180};
        for (int i = 0; i < game.size(); i++) {
            left[i % 2] = Math.max(4, left[i % 2] - 1.3 - (i * 37 % 11) * 0.7);
            moves.append(i / 2 + 1).append(i % 2 == 0 ? ". " : "... ").append(game.plies().get(i).san())
                    .append(String.format(Locale.ROOT, " {[%%clk 0:%02d:%04.1f]} ", (int) left[i % 2] / 60, left[i % 2] % 60));
        }
        boolean white = g.white().equals("Steve");
        String me = "Minecraft_Magnate";
        String other = (white ? g.black() : g.white()) + "_" + (40 + number);
        String loser = g.result() == GameResult.WHITE_WINS ? "white" : "black";
        return "[Event \"Live Chess\"]\n[Site \"Chess.com\"]\n[Date \"2025.11." + String.format("%02d", 3 + number) + "\"]\n[White \"" + (white ? me : other) + "\"]\n[Black \"" + (white ? other : me)
                + "\"]\n[Result \"" + g.result().pgn() + "\"]\n[WhiteElo \"" + (1260 + number * 3) + "\"]\n[BlackElo \"" + (1281 - number * 4) + "\"]\n[TimeControl \"180\"]\n[Termination \""
                + (g.result() == GameResult.DRAW ? "Game drawn by agreement" : (loser.equals("white") == white ? me : other) + " won by checkmate") + "\"]\n\n" + moves + g.result().pgn();
    }

    private String month(List<GameRecord> list) {
        JsonArray all = new JsonArray();
        for (int i = list.size() - 1; i >= 0; i--) {
            int number = games.size() - games.indexOf(list.get(i));
            JsonObject g = new JsonObject();
            g.addProperty("url", "https://www.chess.com/game/live/" + (9000 + number));
            g.addProperty("end_time", 1762200000L + 86_400L * number);
            g.addProperty("rules", "chess");
            g.addProperty("pgn", pgn(list.get(i), number));
            all.add(g);
        }
        JsonObject m = new JsonObject();
        m.add("games", all);
        return m.toString();
    }

    private void publish() {
        answers.put(BASE + "/games/2025/11", month(games.subList(games.size() - published, games.size() - 5)));
    }

    /** One more finished game appears in the newest month. */
    void publishNext() {
        published++;
        publish();
    }

    /** The Daily game in progress, with the player as Black. */
    void daily(String... moves) {
        ChessGame g = new ChessGame();
        StringBuilder text = new StringBuilder();
        for (String m : moves) {
            text.append(g.size() % 2 == 0 ? g.size() / 2 + 1 + ". " : "");
            g.play(g.position().parseUci(m));
            text.append(g.plies().get(g.size() - 1).san()).append(' ');
        }
        JsonObject o = new JsonObject();
        o.addProperty("url", "https://www.chess.com/game/daily/77");
        o.addProperty("move_by", System.currentTimeMillis() / 1000 + 40_000);
        o.addProperty("fen", g.position().toFen());
        o.addProperty("pgn", "[Event \"Let's Play!\"]\n[White \"RookieRiver\"]\n[Black \"Minecraft_Magnate\"]\n[Result \"*\"]\n[TimeControl \"1/86400\"]\n\n" + text + "*");
        o.addProperty("turn", g.sideToMove() == Position.WHITE ? "white" : "black");
        o.addProperty("time_control", "1/86400");
        o.addProperty("rules", "chess");
        o.addProperty("white", "https://api.chess.com/pub/player/rookieriver");
        o.addProperty("black", "https://api.chess.com" + BASE);
        JsonArray all = new JsonArray();
        all.add(o);
        JsonObject answer = new JsonObject();
        answer.add("games", all);
        answers.put(BASE + "/games", answer.toString());
    }

    /** Makes the mod ask this server instead of Chess.com. */
    void install() {
        try {
            Field f = Chess.class.getDeclaredField("chessCom");
            f.setAccessible(true);
            f.set(null, new ChessComClient("http://127.0.0.1:" + server.getAddress().getPort(), 0));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
