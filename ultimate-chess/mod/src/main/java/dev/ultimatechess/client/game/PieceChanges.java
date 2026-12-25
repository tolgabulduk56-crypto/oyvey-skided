package dev.ultimatechess.client.game;

import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.Squares;
import java.util.ArrayList;
import java.util.List;

/** Works out which pieces moved between two positions, so that boards can animate them. */
public record PieceChanges(List<Slide> slides, List<Taken> taken, boolean isJump) {
    public record Slide(int piece, int from, int to) {
    }

    public record Taken(int piece, int square) {
    }

    public static int[] squares(Position pos) {
        int[] s = new int[64];
        for (int i = 0; i < 64; i++) {
            s[i] = pos.at(i);
        }
        return s;
    }

    /** @return the moves that lead from one position to the other; {@code isJump} when they are too different */
    public static PieceChanges between(int[] before, int[] now) {
        List<Slide> slides = new ArrayList<>();
        List<Taken> taken = new ArrayList<>();
        boolean[] used = new boolean[64];
        int changes = 0;
        for (int s = 0; s < 64; s++) {
            if (now[s] != 0 && now[s] != before[s]) {
                changes++;
                int from = source(before, now, used, s, now[s]);
                if (from < 0 && Position.typeOf(now[s]) != Position.PAWN) {
                    // A promoted piece starts as a pawn.
                    from = source(before, now, used, s, Position.piece(Position.colorOf(now[s]), Position.PAWN));
                }
                if (from < 0 && Position.typeOf(now[s]) == Position.PAWN) {
                    // A pawn returns when a promotion is taken back.
                    for (int t = Position.QUEEN; t >= Position.KNIGHT && from < 0; t--) {
                        from = source(before, now, used, s, Position.piece(Position.colorOf(now[s]), t));
                    }
                }
                if (from >= 0) {
                    used[from] = true;
                    slides.add(new Slide(now[s], from, s));
                }
            }
        }
        for (int s = 0; s < 64; s++) {
            if (before[s] != 0 && now[s] != before[s] && !used[s]) {
                changes++;
                taken.add(new Taken(before[s], s));
            }
        }
        boolean jump = changes > 4 || slides.size() > 2 || taken.size() > 1;
        return jump ? new PieceChanges(List.of(), List.of(), true) : new PieceChanges(slides, taken, false);
    }

    private static int source(int[] before, int[] now, boolean[] used, int target, int piece) {
        int best = -1;
        for (int s = 0; s < 64; s++) {
            if (before[s] == piece && now[s] != piece && !used[s] && (best < 0 || Squares.distance(s, target) < Squares.distance(best, target))) {
                best = s;
            }
        }
        return best;
    }
}
