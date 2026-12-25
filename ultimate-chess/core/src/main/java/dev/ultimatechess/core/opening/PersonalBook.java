package dev.ultimatechess.core.opening;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.library.GameRecord;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Opening statistics of the games in the library, from the local player's point of view. */
public final class PersonalBook {
    private static final int DEPTH = 40;

    /** A move the player met in this position; {@code own} tells whether the player chose it. */
    public record Entry(int move, boolean own, int wins, int draws, int losses) {
        public int games() {
            return wins + draws + losses;
        }
    }

    private final Map<Long, Map<Integer, int[]>> positions = new HashMap<>();
    private int games;

    /** Reads all games with a known side of the player and a result. */
    public static PersonalBook of(Collection<GameRecord> records) {
        PersonalBook book = new PersonalBook();
        for (GameRecord r : records) {
            if (r.playerSide() >= 0 && r.result().isDecided() && r.startFen() == null) {
                book.add(r);
            }
        }
        return book;
    }

    private void add(GameRecord r) {
        games++;
        int column = r.result() == GameResult.DRAW ? 1 : r.outcome() > 0 ? 0 : 2;
        ChessGame g = r.toGame();
        Position p = g.positionAt(0);
        for (int i = 0; i < Math.min(DEPTH, g.size()); i++) {
            int move = g.plies().get(i).move();
            int[] n = positions.computeIfAbsent(p.key(), k -> new LinkedHashMap<>()).computeIfAbsent(move, k -> new int[4]);
            n[column]++;
            n[3] |= p.sideToMove() == r.playerSide() ? 1 : 2;
            p.make(move);
        }
    }

    public int games() {
        return games;
    }

    /** Moves played in a position, most frequent first. */
    public List<Entry> moves(Position p) {
        List<Entry> out = new ArrayList<>();
        positions.getOrDefault(p.key(), Map.of()).forEach((move, n) -> out.add(new Entry(move, (n[3] & 1) != 0, n[0], n[1], n[2])));
        out.sort((a, b) -> b.games() - a.games());
        return out;
    }
}
