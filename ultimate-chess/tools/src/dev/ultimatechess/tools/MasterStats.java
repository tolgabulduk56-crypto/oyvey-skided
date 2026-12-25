package dev.ultimatechess.tools;

import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.San;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Developer tool: aggregates PGN collections into opening statistics ("masters.tsv") and into the
 * real opening repertoires of the ten champions ("repertoires.tsv"). Only counts are kept.
 *
 * <pre>java -cp core/build/classes/java/main tools/src/.../MasterStats.java PGN_DIR OUTPUT_DIR</pre>
 */
public final class MasterStats {
    private static final int MAX_PLIES = 24;
    private static final int MIN_POSITION_GAMES = 40;
    private static final int MIN_MOVE_GAMES = 5;

    /** Champion id -> file name and the prefix of the player's name in the PGN tags. */
    private static final Map<String, String[]> CHAMPIONS = new LinkedHashMap<>();

    static {
        CHAMPIONS.put("carlsen", new String[]{"Carlsen.pgn", "Carlsen,M"});
        CHAMPIONS.put("kasparov", new String[]{"Kasparov.pgn", "Kasparov,G"});
        CHAMPIONS.put("fischer", new String[]{"Fischer.pgn", "Fischer,R"});
        CHAMPIONS.put("karpov", new String[]{"Karpov.pgn", "Karpov,A"});
        CHAMPIONS.put("capablanca", new String[]{"Capablanca.pgn", "Capablanca"});
        CHAMPIONS.put("tal", new String[]{"Tal.pgn", "Tal,M"});
        CHAMPIONS.put("lasker", new String[]{"Lasker.pgn", "Lasker,Em"});
        CHAMPIONS.put("anand", new String[]{"Anand.pgn", "Anand,V"});
        CHAMPIONS.put("nakamura", new String[]{"Nakamura.pgn", "Nakamura,Hi"});
        CHAMPIONS.put("polgar", new String[]{"PolgarJ.pgn", "Polgar,J"});
    }

    private static final class Node {
        String line;
        final Map<Integer, int[]> moves = new HashMap<>();
        int games;
    }

    private record Game(String white, String black, String date, String result, List<Integer> moves) {
    }

    public static void main(String[] args) throws IOException {
        Path pgnDir = Path.of(args[0]);
        Path out = Path.of(args[1]);
        Map<Long, Node> master = new HashMap<>();
        Set<String> seen = new HashSet<>();
        TreeMap<String, List<String>> repertoires = new TreeMap<>();
        List<Path> files;
        try (Stream<Path> s = Files.list(pgnDir)) {
            files = s.filter(p -> p.toString().endsWith(".pgn")).sorted().toList();
        }
        int games = 0;
        for (Path file : files) {
            String champion = null;
            for (var e : CHAMPIONS.entrySet()) {
                if (e.getValue()[0].equals(file.getFileName().toString())) {
                    champion = e.getKey();
                }
            }
            Map<Long, Node> asWhite = new HashMap<>();
            Map<Long, Node> asBlack = new HashMap<>();
            for (Game g : read(file)) {
                GameResult r = GameResult.fromPgn(g.result);
                if (!r.isDecided() || g.moves.size() < 10) {
                    continue;
                }
                if (champion != null) {
                    String prefix = CHAMPIONS.get(champion)[1];
                    if (g.white.replace(" ", "").startsWith(prefix)) {
                        add(asWhite, g.moves, r, 18, Position.WHITE);
                    } else if (g.black.replace(" ", "").startsWith(prefix)) {
                        add(asBlack, g.moves, r, 18, Position.BLACK);
                    }
                }
                String id = surname(g.white) + '|' + surname(g.black) + '|' + g.date + '|' + g.moves.hashCode();
                if (seen.add(id)) {
                    games++;
                    add(master, g.moves, r, MAX_PLIES, -1);
                }
            }
            if (champion != null) {
                repertoires.put(champion, rows(champion, asWhite, asBlack));
            }
            System.err.println(file.getFileName() + " -> " + games + " unique games");
        }
        List<Node> nodes = new ArrayList<>(master.values());
        nodes.removeIf(n -> n.games < MIN_POSITION_GAMES);
        nodes.sort(Comparator.comparingInt((Node n) -> n.line.length()).thenComparing(n -> n.line));
        StringBuilder sb = new StringBuilder();
        for (Node n : nodes) {
            List<Map.Entry<Integer, int[]>> moves = new ArrayList<>(n.moves.entrySet());
            boolean root = n.line.isEmpty();
            moves.removeIf(e -> !root && sum(e.getValue()) < MIN_MOVE_GAMES);
            if (moves.isEmpty()) {
                continue;
            }
            moves.sort((a, b) -> sum(b.getValue()) - sum(a.getValue()));
            sb.append(root ? "-" : n.line).append('\t');
            for (int i = 0; i < moves.size(); i++) {
                int[] c = moves.get(i).getValue();
                sb.append(i > 0 ? " " : "").append(Move.uci(moves.get(i).getKey())).append(':')
                        .append(c[0]).append('/').append(c[1]).append('/').append(c[2]);
            }
            sb.append('\n');
        }
        Files.writeString(out.resolve("masters.tsv"), sb.toString());
        StringBuilder rep = new StringBuilder();
        repertoires.values().forEach(rows -> rows.forEach(row -> rep.append(row).append('\n')));
        Files.writeString(out.resolve("repertoires.tsv"), rep.toString());
        System.err.println(games + " games, " + nodes.size() + " positions");
    }

    private static int sum(int[] c) {
        return c[0] + c[1] + c[2];
    }

    private static String surname(String name) {
        int comma = name.indexOf(',');
        return (comma < 0 ? name : name.substring(0, comma)).trim().toLowerCase();
    }

    private static void add(Map<Long, Node> tree, List<Integer> moves, GameResult r, int maxPlies, int onlySide) {
        Position p = Position.start();
        StringBuilder line = new StringBuilder();
        int column = r == GameResult.WHITE_WINS ? 0 : r == GameResult.DRAW ? 1 : 2;
        for (int i = 0; i < Math.min(maxPlies, moves.size()); i++) {
            int m = moves.get(i);
            if (onlySide < 0 || p.sideToMove() == onlySide) {
                Node n = tree.computeIfAbsent(p.key(), k -> new Node());
                if (n.line == null) {
                    n.line = line.toString();
                }
                n.games++;
                n.moves.computeIfAbsent(m, k -> new int[3])[column]++;
            }
            line.append(i > 0 ? " " : "").append(Move.uci(m));
            p.make(m);
        }
    }

    /** champion, side, line, "uci:count ..." for positions seen at least three times. */
    private static List<String> rows(String champion, Map<Long, Node> white, Map<Long, Node> black) {
        List<String> out = new ArrayList<>();
        for (int side = 0; side < 2; side++) {
            List<Node> nodes = new ArrayList<>((side == 0 ? white : black).values());
            nodes.removeIf(n -> n.games < 4);
            nodes.sort(Comparator.comparingInt((Node n) -> n.line.length()).thenComparing(n -> n.line));
            for (Node n : nodes) {
                List<Map.Entry<Integer, int[]>> moves = new ArrayList<>(n.moves.entrySet());
                moves.removeIf(e -> sum(e.getValue()) < 2 || sum(e.getValue()) * 25 < n.games);
                if (moves.isEmpty()) {
                    continue;
                }
                moves.sort((a, b) -> sum(b.getValue()) - sum(a.getValue()));
                StringBuilder sb = new StringBuilder(champion).append('\t').append(side == 0 ? 'w' : 'b').append('\t')
                        .append(n.line.isEmpty() ? "-" : n.line).append('\t');
                for (int i = 0; i < Math.min(6, moves.size()); i++) {
                    sb.append(i > 0 ? " " : "").append(Move.uci(moves.get(i).getKey())).append(':').append(sum(moves.get(i).getValue()));
                }
                out.add(sb.toString());
            }
        }
        return out;
    }

    /** Minimal, fast PGN reader: tags plus the first {@link #MAX_PLIES} moves of each game. */
    private static List<Game> read(Path file) throws IOException {
        List<Game> out = new ArrayList<>();
        String white = "";
        String black = "";
        String date = "";
        String result = "";
        StringBuilder body = new StringBuilder();
        for (String line : Files.readString(file, StandardCharsets.ISO_8859_1).split("\r?\n")) {
            if (line.startsWith("[")) {
                if (body.length() > 0) {
                    finish(out, white, black, date, result, body);
                }
                int q1 = line.indexOf('"');
                int q2 = line.lastIndexOf('"');
                if (q1 < 0 || q2 <= q1) {
                    continue;
                }
                String value = line.substring(q1 + 1, q2);
                if (line.startsWith("[White ")) {
                    white = value;
                } else if (line.startsWith("[Black ")) {
                    black = value;
                } else if (line.startsWith("[Date ")) {
                    date = value;
                } else if (line.startsWith("[Result ")) {
                    result = value;
                }
            } else if (!line.isBlank()) {
                body.append(line).append(' ');
            }
        }
        if (body.length() > 0) {
            finish(out, white, black, date, result, body);
        }
        return out;
    }

    private static void finish(List<Game> out, String white, String black, String date, String result, StringBuilder body) {
        List<Integer> moves = new ArrayList<>();
        Position p = Position.start();
        for (String token : body.toString().replaceAll("\\{[^}]*}", " ").split("\\s+")) {
            String san = token.replaceFirst("^\\d+\\.+", "");
            if (san.isEmpty()) {
                continue;
            }
            int m = San.parse(p, san);
            if (m == Move.NONE || moves.size() >= MAX_PLIES) {
                break;
            }
            moves.add(m);
            p.make(m);
        }
        body.setLength(0);
        out.add(new Game(white, black, date, result, moves));
    }
}
