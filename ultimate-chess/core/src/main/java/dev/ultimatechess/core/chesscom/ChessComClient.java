package dev.ultimatechess.core.chesscom;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Pgn;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.library.GameRecord;
import dev.ultimatechess.core.puzzles.Puzzle;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Read-only access to Chess.com through its official Published Data API.
 *
 * <p>The API offers public data without any login: profiles, ratings, finished games and ongoing
 * Daily games. It cannot play moves and does not contain live games before they are finished.
 * As the API rules ask for, requests are sent one at a time, unchanged data is not downloaded twice
 * (ETag and Last-Modified) and the client backs off when it is told to slow down.
 */
public final class ChessComClient implements AutoCloseable {
    public static final String PRODUCTION = "https://api.chess.com";
    private static final int MAX_BODY = 40 * 1024 * 1024;
    /** Characters kept for answers that may come again; months with many games are large. */
    private static final int CACHE_SIZE = 12 * 1024 * 1024;
    /** Even fresh answers may be reused for this long; the API itself caches for hours. */
    private static final long REUSE_MILLIS = 60_000;

    /** A request that failed for a reason worth telling the user. */
    public static final class ChessComException extends IOException {
        public ChessComException(String message) {
            super(message);
        }
    }

    /** Public profile. */
    public record Player(String username, String name, String title, String url, long joined, long lastOnline, String status, int followers) {
    }

    /** One rating of a player; zero values mean "never played". */
    public record Stat(String label, int current, int best, int wins, int losses, int draws) {
        public int games() {
            return wins + losses + draws;
        }
    }

    /** An ongoing Daily (correspondence) game. */
    public record OngoingGame(String url, String white, String black, String fen, String pgn, int turn, long moveBy, String timeControl) {
        /** The game so far; falls back to the bare position when the PGN is incomplete. */
        public ChessGame toGame() {
            try {
                return Pgn.parse(pgn).game();
            } catch (IllegalArgumentException e) {
                return new ChessGame(fen);
            }
        }
    }

    private record Cached(String etag, String lastModified, String body, long time) {
    }

    private final String base;
    private final long reuseMillis;
    private final HttpClient http;
    private final ExecutorService queue;
    private final Map<String, Cached> cache = new LinkedHashMap<>(16, 0.75f, true);
    private long blockedUntil;

    public ChessComClient() {
        this(PRODUCTION, REUSE_MILLIS);
    }

    /** @param base scheme and host; another value than {@link #PRODUCTION} is only useful for tests */
    public ChessComClient(String base) {
        this(base, REUSE_MILLIS);
    }

    /** @param reuseMillis time during which an answer is used again without asking */
    public ChessComClient(String base, long reuseMillis) {
        this.base = base;
        this.reuseMillis = reuseMillis;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();
        // A single thread keeps the requests strictly serial.
        this.queue = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "Chess.com requests");
            t.setDaemon(true);
            return t;
        });
    }

    private interface Task<T> {
        T run() throws IOException, InterruptedException;
    }

    private <T> CompletableFuture<T> async(Task<T> task) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return task.run();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CompletionException(new ChessComException("Interrupted."));
            } catch (IOException e) {
                throw new CompletionException(e);
            } catch (JsonParseException | IllegalStateException | ClassCastException | NumberFormatException e) {
                throw new CompletionException(new ChessComException("Chess.com sent an unexpected answer."));
            }
        }, queue);
    }

    public static String normalize(String username) throws ChessComException {
        String name = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
        if (!name.matches("[a-z0-9_-]{2,30}")) {
            throw new ChessComException("That is not a valid Chess.com username.");
        }
        return name;
    }

    // ------------------------------------------------------------ requests

    public CompletableFuture<Player> player(String username) {
        return async(() -> {
            JsonObject o = get("/pub/player/" + normalize(username));
            return new Player(text(o, "username"), text(o, "name"), text(o, "title"), text(o, "url"), number(o, "joined"),
                    number(o, "last_online"), text(o, "status"), (int) number(o, "followers"));
        });
    }

    public CompletableFuture<List<Stat>> stats(String username) {
        return async(() -> {
            JsonObject o = get("/pub/player/" + normalize(username) + "/stats");
            List<Stat> out = new ArrayList<>();
            String[][] kinds = {{"chess_bullet", "Bullet"}, {"chess_blitz", "Blitz"}, {"chess_rapid", "Rapid"}, {"chess_daily", "Daily"}};
            for (String[] kind : kinds) {
                JsonObject s = object(o, kind[0]);
                if (s != null) {
                    JsonObject record = object(s, "record");
                    out.add(new Stat(kind[1], (int) number(object(s, "last"), "rating"), (int) number(object(s, "best"), "rating"),
                            (int) number(record, "win"), (int) number(record, "loss"), (int) number(record, "draw")));
                }
            }
            JsonObject tactics = object(o, "tactics");
            if (tactics != null) {
                int highest = (int) number(object(tactics, "highest"), "rating");
                out.add(new Stat("Puzzles", highest, highest, 0, 0, 0));
            }
            return out;
        });
    }

    /** Ongoing Daily games; live games are not part of the API. */
    public CompletableFuture<List<OngoingGame>> ongoing(String username) {
        return async(() -> {
            List<OngoingGame> out = new ArrayList<>();
            for (JsonElement e : array(get("/pub/player/" + normalize(username) + "/games"), "games")) {
                JsonObject g = e.getAsJsonObject();
                if (!text(g, "rules").equals("chess") || !Position.isValidFen(text(g, "fen"))) {
                    continue;
                }
                String pgn = text(g, "pgn");
                out.add(new OngoingGame(text(g, "url"), name(g, pgn, "White"), name(g, pgn, "Black"), text(g, "fen"),
                        pgn, text(g, "turn").equals("black") ? Position.BLACK : Position.WHITE, number(g, "move_by"), text(g, "time_control")));
            }
            return out;
        });
    }

    /** Player of a Daily game. The address has the name in lower case, the PGN as the player writes it. */
    private static String name(JsonObject game, String pgn, String side) {
        String plain = lastSegment(text(game, side.toLowerCase(Locale.ROOT)));
        Matcher m = Pattern.compile("\\[" + side + " \"([^\"]*)\"]").matcher(pgn);
        return m.find() && m.group(1).equalsIgnoreCase(plain) ? m.group(1) : plain;
    }

    /** Months with games, newest first, as "2025/03". */
    public CompletableFuture<List<String>> archives(String username) {
        return async(() -> {
            List<String> out = new ArrayList<>();
            for (JsonElement e : array(get("/pub/player/" + normalize(username) + "/games/archives"), "archives")) {
                String url = e.getAsString();
                String month = url.substring(Math.max(0, url.length() - 7));
                if (month.matches("\\d{4}/\\d{2}")) {
                    out.add(0, month);
                }
            }
            return out;
        });
    }

    /** Finished standard games of one month, newest first, ready for the library. */
    public CompletableFuture<List<GameRecord>> games(String username, String month) {
        return async(() -> {
            String user = normalize(username);
            if (!month.matches("\\d{4}/\\d{2}")) {
                throw new ChessComException("Unknown month " + month + ".");
            }
            List<GameRecord> out = new ArrayList<>();
            for (JsonElement e : array(get("/pub/player/" + user + "/games/" + month), "games")) {
                JsonObject g = e.getAsJsonObject();
                if (!text(g, "rules").equals("chess") || text(g, "pgn").isEmpty()) {
                    continue; // variants
                }
                try {
                    out.add(0, GameRecord.fromPgn(Pgn.parse(text(g, "pgn")), GameRecord.Source.CHESS_COM, user, number(g, "end_time") * 1000)
                            .withLink(text(g, "url")));
                } catch (IllegalArgumentException ignored) {
                    // a single unreadable game must not hide the others
                }
            }
            return out;
        });
    }

    /** Chess.com's daily puzzle. */
    public CompletableFuture<Puzzle> dailyPuzzle() {
        return async(() -> {
            JsonObject o = get("/pub/puzzle");
            ChessGame line = Pgn.parse(text(o, "pgn")).game();
            if (line.size() == 0) {
                throw new ChessComException("Today's puzzle has no solution attached.");
            }
            return new Puzzle("chesscom-" + number(o, "publish_time"), line.startFen(), 0, line.moves(), List.of(), 1500,
                    List.of(), Puzzle.Origin.CHESS_COM, text(o, "title"));
        });
    }

    // ----------------------------------------------------------- transport

    private JsonObject get(String path) throws IOException, InterruptedException {
        String url = base + path;
        Cached known = cache.get(url);
        long now = System.currentTimeMillis();
        if (known != null && now - known.time < reuseMillis) {
            return JsonParser.parseString(known.body).getAsJsonObject();
        }
        for (int attempt = 0; ; attempt++) {
            if (System.currentTimeMillis() < blockedUntil) {
                throw new ChessComException("Chess.com asked us to slow down. Try again in " + ((blockedUntil - System.currentTimeMillis()) / 1000 + 1) + " s.");
            }
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(25))
                    .header("User-Agent", "UltimateChessMod/1.0 (Minecraft client mod)").header("Accept", "application/json");
            if (known != null && known.etag != null) {
                request.header("If-None-Match", known.etag);
            }
            if (known != null && known.lastModified != null) {
                request.header("If-Modified-Since", known.lastModified);
            }
            HttpResponse<String> r;
            try {
                r = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
            } catch (IOException e) {
                throw new ChessComException("Chess.com cannot be reached. Check your internet connection.");
            }
            switch (r.statusCode()) {
                case 200 -> {
                    if (r.body().length() > MAX_BODY) {
                        throw new ChessComException("The answer from Chess.com is too large.");
                    }
                    remember(url, new Cached(r.headers().firstValue("ETag").orElse(null), r.headers().firstValue("Last-Modified").orElse(null), r.body(), System.currentTimeMillis()));
                    return JsonParser.parseString(r.body()).getAsJsonObject();
                }
                case 304 -> {
                    remember(url, new Cached(known.etag, known.lastModified, known.body, System.currentTimeMillis()));
                    return JsonParser.parseString(known.body).getAsJsonObject();
                }
                case 404, 410 -> throw new ChessComException("Chess.com has no data for this player.");
                case 429 -> {
                    long wait = r.headers().firstValue("Retry-After").map(v -> v.matches("\\d{1,4}") ? Long.parseLong(v) * 1000 : 0L).orElse(0L);
                    if (attempt == 0 && wait <= 3000) {
                        Thread.sleep(Math.max(wait, 1500));
                        continue;
                    }
                    blockedUntil = System.currentTimeMillis() + Math.max(wait, 60_000);
                }
                default -> {
                    if (r.statusCode() >= 500 && attempt == 0) {
                        Thread.sleep(800);
                        continue;
                    }
                    throw new ChessComException("Chess.com answered with error " + r.statusCode() + ".");
                }
            }
        }
    }

    private void remember(String url, Cached answer) {
        cache.put(url, answer);
        long size = cache.values().stream().mapToLong(c -> c.body.length()).sum();
        for (Iterator<Cached> i = cache.values().iterator(); size > CACHE_SIZE && cache.size() > 1; ) {
            size -= i.next().body.length();
            i.remove();
        }
    }

    private static String text(JsonObject o, String key) {
        return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    private static long number(JsonObject o, String key) {
        return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsLong() : 0;
    }

    private static JsonObject object(JsonObject o, String key) {
        return o != null && o.has(key) && o.get(key).isJsonObject() ? o.getAsJsonObject(key) : null;
    }

    private static JsonArray array(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonArray() ? o.getAsJsonArray(key) : new JsonArray();
    }

    private static String lastSegment(String url) {
        return url.substring(url.lastIndexOf('/') + 1);
    }

    @Override
    public void close() {
        queue.shutdownNow();
        http.shutdownNow();
    }
}
