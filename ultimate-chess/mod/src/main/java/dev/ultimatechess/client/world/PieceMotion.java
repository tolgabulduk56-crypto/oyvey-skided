package dev.ultimatechess.client.world;

import dev.ultimatechess.client.game.PieceChanges;
import dev.ultimatechess.core.chess.Position;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Follows the position of a board and turns differences into movements. */
final class PieceMotion {
    static final class Slide {
        final int piece;
        final int from;
        final int to;
        final double start;
        final float duration;
        final float lift;

        Slide(PieceChanges.Slide s, double start, float duration) {
            piece = s.piece();
            from = s.from();
            to = s.to();
            this.start = start;
            this.duration = duration;
            lift = Position.typeOf(piece) == Position.KNIGHT ? 1.05f : 0.22f;
        }

        /** Between 0 and 1 with a soft start and end. */
        float progress(double now) {
            float t = (float) Math.max(0, Math.min(1, (now - start) / duration));
            return t * t * (3 - 2 * t);
        }
    }

    static final class Taken {
        final int piece;
        final int square;
        /** Moment in which the capturing piece arrives. */
        final double start;
        boolean announced;

        Taken(PieceChanges.Taken t, double start) {
            piece = t.piece();
            square = t.square();
            this.start = start;
        }
    }

    static final float VANISH = 0.32f;
    private int[] shown;
    final List<Slide> slides = new ArrayList<>();
    final List<Taken> taken = new ArrayList<>();
    /** When a new set of pieces was put on the board. */
    double setup = -10;

    static double now() {
        return System.nanoTime() / 1e9;
    }

    /** @return whether something moved since the last call */
    boolean update(Position pos, float duration) {
        double now = now();
        int[] next = PieceChanges.squares(pos);
        boolean changed = shown != null && !Arrays.equals(shown, next);
        if (changed) {
            PieceChanges c = PieceChanges.between(shown, next);
            slides.clear();
            taken.clear();
            if (c.isJump()) {
                setup = now;
            } else if (duration > 0.01f) {
                for (PieceChanges.Slide s : c.slides()) {
                    float distance = (float) Math.hypot(WorldBoard.squareX(s.from()) - WorldBoard.squareX(s.to()), WorldBoard.squareZ(s.from()) - WorldBoard.squareZ(s.to()));
                    slides.add(new Slide(s, now, duration * (0.8f + 0.07f * distance)));
                }
                for (PieceChanges.Taken t : c.taken()) {
                    taken.add(new Taken(t, now + (slides.isEmpty() ? 0 : slides.get(0).duration * 0.62)));
                }
            }
        }
        shown = next;
        slides.removeIf(s -> now > s.start + s.duration);
        taken.removeIf(t -> now > t.start + VANISH);
        return changed;
    }

    /** The slide that ends on a square, or null. */
    Slide slideTo(int square) {
        for (Slide s : slides) {
            if (s.to == square) {
                return s;
            }
        }
        return null;
    }

    /** Height from which a piece still falls after a new set was put up, 0 when it stands. */
    float drop(int square, double now) {
        float t = (float) (now - setup) - (square % 8 + square / 8) * 0.022f;
        if (t > 0.4f) {
            return 0;
        }
        float k = Math.max(0, t) / 0.4f;
        return (1 - k) * (1 - k);
    }
}
