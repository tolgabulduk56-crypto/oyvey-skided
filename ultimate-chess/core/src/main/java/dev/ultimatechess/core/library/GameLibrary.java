package dev.ultimatechess.core.library;

import com.google.gson.JsonParseException;
import dev.ultimatechess.core.analysis.GameReport;
import dev.ultimatechess.core.chess.Pgn;
import dev.ultimatechess.core.util.Json;
import dev.ultimatechess.core.util.JsonFile;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * All games of the player, stored as one JSON object per line. New versions of a game are appended;
 * the file is compacted when it is loaded. Reviews live in separate compressed files.
 */
public final class GameLibrary {
    /** Outcome of a PGN import. */
    public record ImportResult(List<GameRecord> added, int duplicates, List<String> errors) {
    }

    private record Line(GameRecord game, String deleted) {
    }

    private final Path file;
    private final Path reports;
    private final Map<String, GameRecord> games = new LinkedHashMap<>();
    private int revision;

    public GameLibrary(Path directory) throws IOException {
        this.file = directory.resolve("games.jsonl");
        this.reports = directory.resolve("reviews");
        Files.createDirectories(reports);
        load();
    }

    private void load() throws IOException {
        if (!Files.isRegularFile(file)) {
            return;
        }
        int lines = 0;
        boolean damaged = false;
        try (BufferedReader in = Files.newBufferedReader(file)) {
            for (String s = in.readLine(); s != null; s = in.readLine()) {
                lines++;
                try {
                    Line line = Json.GSON.fromJson(s, Line.class);
                    if (line == null) {
                        continue;
                    }
                    if (line.deleted() != null) {
                        games.remove(line.deleted());
                    } else if (line.game() != null && line.game().id() != null) {
                        games.put(line.game().id(), line.game());
                    }
                } catch (JsonParseException e) {
                    damaged = true; // a line cut off by a crash must not take the other games with it
                }
            }
        }
        if (damaged || lines > games.size() * 1.3 + 20) {
            StringBuilder sb = new StringBuilder();
            for (GameRecord g : games.values()) {
                sb.append(Json.GSON.toJson(new Line(g, null))).append('\n');
            }
            JsonFile.writeAtomically(file, sb.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    private void append(Line line) throws IOException {
        Files.writeString(file, Json.GSON.toJson(line) + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    /** Adds a game or replaces the one with the same id. */
    public synchronized void save(GameRecord game) throws IOException {
        games.put(game.id(), game);
        revision++;
        append(new Line(game, null));
    }

    public synchronized void delete(String id) throws IOException {
        if (games.remove(id) != null) {
            revision++;
            append(new Line(null, id));
            Files.deleteIfExists(reportFile(id));
        }
    }

    public synchronized GameRecord get(String id) {
        return games.get(id);
    }

    public synchronized int size() {
        return games.size();
    }

    /** Changes whenever a game was added, changed or deleted. */
    public synchronized int revision() {
        return revision;
    }

    /** Matching games, newest first. */
    public synchronized List<GameRecord> find(GameFilter filter) {
        List<GameRecord> out = new ArrayList<>();
        for (GameRecord g : games.values()) {
            if (filter.test(g)) {
                out.add(g);
            }
        }
        out.sort((a, b) -> Long.compare(b.time(), a.time()));
        return out;
    }

    public synchronized ImportResult importPgn(String text, GameRecord.Source source, String playerName) throws IOException {
        Pgn.Import parsed = Pgn.parseAll(text);
        List<GameRecord> all = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (Pgn.Parsed p : parsed.games()) {
            all.add(GameRecord.fromPgn(p, source, playerName, now));
        }
        List<GameRecord> added = addAll(all);
        return new ImportResult(added, all.size() - added.size(), parsed.errors());
    }

    public boolean isDuplicate(GameRecord g) {
        return findSame(g) != null;
    }

    /** The stored copy of a game that arrives a second time, or null. */
    public synchronized GameRecord findSame(GameRecord g) {
        for (GameRecord other : games.values()) {
            if (g.link() != null && g.link().equals(other.link())
                    || g.moves().equals(other.moves()) && g.white().equals(other.white()) && g.black().equals(other.black())
                    && Math.abs(g.time() - other.time()) < 86_400_000L) {
                return other;
            }
        }
        return null;
    }

    /** Those of the given games that are not stored yet; fast for long lists. */
    public synchronized List<GameRecord> missing(Collection<GameRecord> list) {
        Set<String> links = new HashSet<>();
        Map<String, List<Long>> times = new HashMap<>();
        for (GameRecord g : games.values()) {
            remember(g, links, times);
        }
        List<GameRecord> out = new ArrayList<>();
        for (GameRecord g : list) {
            boolean known = g.link() != null && links.contains(g.link())
                    || times.getOrDefault(content(g), List.of()).stream().anyMatch(t -> Math.abs(t - g.time()) < 86_400_000L);
            if (!known) {
                out.add(g);
                remember(g, links, times);
            }
        }
        return out;
    }

    private static void remember(GameRecord g, Set<String> links, Map<String, List<Long>> times) {
        if (g.link() != null) {
            links.add(g.link());
        }
        times.computeIfAbsent(content(g), k -> new ArrayList<>(1)).add(g.time());
    }

    private static String content(GameRecord g) {
        return g.white() + '\n' + g.black() + '\n' + g.moves();
    }

    /** Stores all games that are not stored yet. @return the added ones */
    public synchronized List<GameRecord> addAll(Collection<GameRecord> list) throws IOException {
        List<GameRecord> added = missing(list);
        if (added.isEmpty()) {
            return added;
        }
        StringBuilder sb = new StringBuilder();
        for (GameRecord g : added) {
            games.put(g.id(), g);
            sb.append(Json.GSON.toJson(new Line(g, null))).append('\n');
        }
        revision++;
        Files.writeString(file, sb, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        return added;
    }

    public static String exportPgn(Collection<GameRecord> games) {
        StringBuilder sb = new StringBuilder();
        for (GameRecord g : games) {
            sb.append(g.toPgn()).append('\n');
        }
        return sb.toString();
    }

    // ------------------------------------------------------------- reviews

    private Path reportFile(String id) {
        return reports.resolve(id.replaceAll("[^A-Za-z0-9-]", "_") + ".json.gz");
    }

    public boolean hasReport(String id) {
        return Files.isRegularFile(reportFile(id));
    }

    /** Stores the review and the accuracy shown in the game list. */
    public synchronized void saveReport(String id, GameReport report) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Writer w = new OutputStreamWriter(new GZIPOutputStream(out), StandardCharsets.UTF_8)) {
            Json.GSON.toJson(report, w);
        }
        JsonFile.writeAtomically(reportFile(id), out.toByteArray());
        GameRecord g = games.get(id);
        if (g != null) {
            save(g.withAccuracy(report.white().accuracy(), report.black().accuracy()));
        }
    }

    /** @return the stored review, or null when there is none or it cannot be read */
    public GameReport loadReport(String id) {
        Path path = reportFile(id);
        if (!Files.isRegularFile(path)) {
            return null;
        }
        try (InputStreamReader in = new InputStreamReader(new GZIPInputStream(Files.newInputStream(path)), StandardCharsets.UTF_8)) {
            return Json.GSON.fromJson(in, GameReport.class);
        } catch (IOException | JsonParseException e) {
            return null;
        }
    }
}
