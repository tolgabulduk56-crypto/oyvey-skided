package dev.ultimatechess.core.bots;

import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** Opening moves a champion really played, with their frequencies. */
public final class Repertoire {
    private static final String FILE = "/assets/ultimatechess/data/repertoires.tsv";
    private static final Map<Champion, Repertoire> CACHE = new EnumMap<>(Champion.class);

    private final Map<Long, int[][]> white = new HashMap<>();
    private final Map<Long, int[][]> black = new HashMap<>();

    private Repertoire(Champion champion) {
        String prefix = champion.id() + "\t";
        try (InputStream in = Repertoire.class.getResourceAsStream(FILE)) {
            if (in == null) {
                return;
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (line.startsWith(prefix)) {
                    add(line.split("\t"));
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read the opening repertoires", e);
        }
    }

    public static synchronized Repertoire of(Champion champion) {
        return CACHE.computeIfAbsent(champion, Repertoire::new);
    }

    private void add(String[] c) {
        Position p = Position.start();
        if (!c[2].equals("-")) {
            for (String uci : c[2].split(" ")) {
                p.make(p.parseUci(uci));
            }
        }
        String[] entries = c[3].split(" ");
        int[][] moves = new int[entries.length][];
        for (int i = 0; i < entries.length; i++) {
            int colon = entries[i].indexOf(':');
            moves[i] = new int[]{p.parseUci(entries[i].substring(0, colon)), Integer.parseInt(entries[i].substring(colon + 1))};
        }
        (c[1].equals("w") ? white : black).put(p.key(), moves);
    }

    public int size() {
        return white.size() + black.size();
    }

    /** A move picked with the champion's own frequencies, or {@link Move#NONE} outside the repertoire. */
    public int pick(Position position, Random random) {
        int[][] moves = (position.sideToMove() == Position.WHITE ? white : black).get(position.key());
        if (moves == null) {
            return Move.NONE;
        }
        double total = 0;
        for (int[] m : moves) {
            total += Math.pow(m[1], 0.85);
        }
        double r = random.nextDouble() * total;
        for (int[] m : moves) {
            r -= Math.pow(m[1], 0.85);
            if (r <= 0) {
                return m[0];
            }
        }
        return moves[0][0];
    }
}
