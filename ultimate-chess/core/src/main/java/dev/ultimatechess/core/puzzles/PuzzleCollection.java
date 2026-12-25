package dev.ultimatechess.core.puzzles;

import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;

/** The bundled puzzles (from the public Lichess puzzle database, CC0). Rows are only parsed when needed. */
public final class PuzzleCollection {
    private static final String FILE = "/assets/ultimatechess/data/puzzles.tsv";
    private static volatile PuzzleCollection instance;

    private record Row(String id, int rating, String themes, String raw) {
        boolean has(String theme) {
            return (" " + themes + " ").contains(" " + theme + " ");
        }
    }

    private final List<Row> rows = new ArrayList<>();

    private PuzzleCollection() {
        try (InputStream in = PuzzleCollection.class.getResourceAsStream(FILE)) {
            if (in == null) {
                return;
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                String[] c = line.split("\t");
                if (c.length >= 5) {
                    rows.add(new Row(c[0], Integer.parseInt(c[3]), c[4], line));
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read the puzzle collection", e);
        }
    }

    public static PuzzleCollection get() {
        PuzzleCollection c = instance;
        if (c == null) {
            synchronized (PuzzleCollection.class) {
                c = instance;
                if (c == null) {
                    instance = c = new PuzzleCollection();
                }
            }
        }
        return c;
    }

    public int size() {
        return rows.size();
    }

    public int count(String theme) {
        int n = 0;
        for (Row r : rows) {
            if (r.has(theme)) {
                n++;
            }
        }
        return n;
    }

    /**
     * Picks an unseen puzzle close to a target rating; the search widens until something fits.
     *
     * @param themes any of these themes is fine; empty for all
     * @return null only when every matching puzzle has been seen
     */
    public Puzzle pick(int target, Set<String> themes, Predicate<String> seen, Random random) {
        for (int window = 60; window <= 3200; window *= 2) {
            Row chosen = null;
            int count = 0;
            for (Row r : rows) {
                if (Math.abs(r.rating - target) <= window && matches(r, themes) && !seen.test(r.id) && random.nextInt(++count) == 0) {
                    chosen = r;
                }
            }
            if (chosen != null && (count >= 6 || window > 800)) {
                return parse(chosen);
            }
        }
        return null;
    }

    private static boolean matches(Row r, Set<String> themes) {
        if (themes.isEmpty()) {
            return true;
        }
        for (String t : themes) {
            if (r.has(t)) {
                return true;
            }
        }
        return false;
    }

    /** The same puzzle for everyone on a given day, of medium difficulty and at least two moves long. */
    public Puzzle daily(LocalDate day) {
        Random random = new Random(day.toEpochDay() * 0x9E3779B97F4A7C15L);
        for (int i = 0; i < 10_000 && !rows.isEmpty(); i++) {
            Row r = rows.get(random.nextInt(rows.size()));
            if (r.rating >= 1200 && r.rating <= 1900 && !r.has("mateIn1") && !r.has("oneMove")) {
                return parse(r);
            }
        }
        return rows.isEmpty() ? null : parse(rows.get(0));
    }

    public Puzzle byId(String id) {
        for (Row r : rows) {
            if (r.id.equals(id)) {
                return parse(r);
            }
        }
        return null;
    }

    public Puzzle at(int index) {
        return parse(rows.get(index));
    }

    private static Puzzle parse(Row row) {
        String[] c = row.raw.split("\t");
        Position p = Position.fromFen(c[1]);
        List<Integer> moves = new ArrayList<>();
        for (String uci : c[2].split(" ")) {
            int m = p.parseUci(uci);
            if (m == Move.NONE) {
                throw new IllegalStateException("Puzzle " + row.id + " has an illegal move " + uci);
            }
            moves.add(m);
            p.make(m);
        }
        return new Puzzle(row.id, c[1], moves.get(0), List.copyOf(moves.subList(1, moves.size())), List.of(), row.rating,
                Arrays.asList(row.themes.split(" ")), Puzzle.Origin.COLLECTION, "");
    }
}
