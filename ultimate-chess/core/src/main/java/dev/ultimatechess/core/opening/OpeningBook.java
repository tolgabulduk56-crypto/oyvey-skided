package dev.ultimatechess.core.opening;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.San;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Opening names, theory tree and master statistics. Everything is keyed by position, so
 * transpositions are recognised.
 */
public final class OpeningBook {
    /** A named opening. {@code line} is the SAN move sequence that defines it. */
    public record Opening(String eco, String name, List<String> line) {
        /** "Sicilian Defense" for "Sicilian Defense: Najdorf Variation". */
        public String family() {
            int colon = name.indexOf(':');
            return colon < 0 ? name : name.substring(0, colon);
        }

        public String variation() {
            int colon = name.indexOf(':');
            return colon < 0 ? "" : name.substring(colon + 1).trim();
        }
    }

    /** Results of master games that reached a position by a given move. */
    public record Stats(int whiteWins, int draws, int blackWins) {
        public static final Stats EMPTY = new Stats(0, 0, 0);

        public int total() {
            return whiteWins + draws + blackWins;
        }
    }

    /** One known continuation from a position. */
    public record Continuation(int move, String san, int namedLines, Stats masters, Opening leadsTo) {
    }

    private static final String DATA = "/assets/ultimatechess/data/";
    private static volatile OpeningBook instance;

    private final Map<Long, Opening> names = new HashMap<>();
    private final Map<Long, Map<Integer, Integer>> theory = new HashMap<>();
    private final Map<Long, Map<Integer, Stats>> masters = new HashMap<>();
    private final List<Opening> all = new ArrayList<>();
    private int masterGames;

    private OpeningBook() {
        load("openings.tsv", this::addNamedLine);
        load("masters.tsv", this::addMasterRow);
    }

    /** Loads the book on first use (about 100 ms); call it from a worker thread when possible. */
    public static OpeningBook get() {
        OpeningBook book = instance;
        if (book == null) {
            synchronized (OpeningBook.class) {
                book = instance;
                if (book == null) {
                    instance = book = new OpeningBook();
                }
            }
        }
        return book;
    }

    private interface RowReader {
        void accept(String[] columns);
    }

    private static void load(String file, RowReader reader) {
        try (InputStream in = OpeningBook.class.getResourceAsStream(DATA + file)) {
            if (in == null) {
                return;
            }
            BufferedReader lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                if (!line.isBlank()) {
                    reader.accept(line.split("\t"));
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + file, e);
        }
    }

    private void addNamedLine(String[] c) {
        List<String> line = List.of(c[2].split(" "));
        Opening opening = new Opening(c[0], c[1], line);
        Position p = Position.start();
        for (String san : line) {
            int move = San.parse(p, san);
            if (move == Move.NONE) {
                throw new IllegalStateException("Bad opening line: " + c[1]);
            }
            theory.computeIfAbsent(p.key(), k -> new HashMap<>(4)).merge(move, 1, Integer::sum);
            p.make(move);
        }
        names.put(p.key(), opening);
        all.add(opening);
    }

    /** Row format: moves in UCI leading to the position, then "uci:white/draw/black" per continuation. */
    private void addMasterRow(String[] c) {
        Position p = Position.start();
        if (!c[0].equals("-")) {
            for (String uci : c[0].split(" ")) {
                p.make(p.parseUci(uci));
            }
        }
        Map<Integer, Stats> moves = new LinkedHashMap<>();
        for (String entry : c[1].split(" ")) {
            String[] parts = entry.split("[:/]");
            moves.put(p.parseUci(parts[0]), new Stats(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3])));
        }
        masters.put(p.key(), moves);
        if (p.historySize() == 0) {
            masterGames = moves.values().stream().mapToInt(Stats::total).sum();
        }
    }

    /** Number of master games behind {@link Continuation#masters}. */
    public int masterGames() {
        return masterGames;
    }

    public List<Opening> all() {
        return Collections.unmodifiableList(all);
    }

    /** The opening defined exactly by this position, or null. */
    public Opening at(Position position) {
        return names.get(position.key());
    }

    /** Whether theory knows this position, i.e. it occurs inside at least one named line. */
    public boolean isBook(Position position) {
        long key = position.key();
        return names.containsKey(key) || theory.containsKey(key) || masters.containsKey(key);
    }

    /** The most specific name reached during the first {@code plies} half-moves, or null. */
    public Opening classify(ChessGame game, int plies) {
        if (!game.isStandardStart()) {
            return null;
        }
        Position p = Position.start();
        Opening last = null;
        for (int i = 0; i < Math.min(plies, Math.min(game.size(), 40)); i++) {
            p.make(game.plies().get(i).move());
            Opening o = names.get(p.key());
            if (o != null) {
                last = o;
            }
        }
        return last;
    }

    public Opening classify(ChessGame game) {
        return classify(game, Integer.MAX_VALUE);
    }

    /** Known moves from a position, most played by masters first, then by number of named lines. */
    public List<Continuation> continuations(Position position) {
        Map<Integer, Integer> lines = theory.getOrDefault(position.key(), Map.of());
        Map<Integer, Stats> played = masters.getOrDefault(position.key(), Map.of());
        Map<Integer, Continuation> out = new LinkedHashMap<>();
        for (int move : position.legalMoves()) {
            int count = lines.getOrDefault(move, 0);
            Stats stats = played.getOrDefault(move, Stats.EMPTY);
            if (count == 0 && stats.total() == 0) {
                continue;
            }
            String san = San.format(position, move);
            position.make(move);
            Opening next = names.get(position.key());
            position.unmake();
            out.put(move, new Continuation(move, san, count, stats, next));
        }
        List<Continuation> list = new ArrayList<>(out.values());
        list.sort((a, b) -> a.masters().total() != b.masters().total()
                ? b.masters().total() - a.masters().total() : b.namedLines() - a.namedLines());
        return list;
    }

    /** Case-insensitive search over names and ECO codes; all words must match. */
    public List<Opening> search(String query, int limit) {
        String[] words = query.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Opening> out = new ArrayList<>();
        for (Opening o : all) {
            String text = (o.eco() + " " + o.name()).toLowerCase(Locale.ROOT);
            boolean match = true;
            for (String w : words) {
                match &= text.contains(w);
            }
            if (match) {
                out.add(o);
            }
        }
        out.sort((a, b) -> a.line().size() != b.line().size() ? a.line().size() - b.line().size() : a.name().compareTo(b.name()));
        return out.size() > limit ? out.subList(0, limit) : out;
    }
}
