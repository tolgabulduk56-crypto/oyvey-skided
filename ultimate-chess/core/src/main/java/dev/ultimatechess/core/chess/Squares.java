package dev.ultimatechess.core.chess;

/** Helpers for square indices (a1 = 0 ... h8 = 63). */
public final class Squares {
    private Squares() {
    }

    public static int of(int file, int rank) {
        return rank * 8 + file;
    }

    public static int file(int sq) {
        return sq & 7;
    }

    public static int rank(int sq) {
        return sq >> 3;
    }

    public static String name(int sq) {
        return "" + (char) ('a' + (sq & 7)) + (char) ('1' + (sq >> 3));
    }

    /** Returns -1 when the text is not a square name. */
    public static int parse(String name) {
        if (name == null || name.length() != 2) {
            return -1;
        }
        int f = name.charAt(0) - 'a';
        int r = name.charAt(1) - '1';
        return f < 0 || f > 7 || r < 0 || r > 7 ? -1 : of(f, r);
    }

    public static boolean isLight(int sq) {
        return ((sq & 7) + (sq >> 3) & 1) == 1;
    }

    /** Rank as seen by a color: 0 is that side's back rank. */
    public static int relativeRank(int color, int sq) {
        return color == Position.WHITE ? sq >> 3 : 7 - (sq >> 3);
    }

    /** King-move distance between two squares. */
    public static int distance(int a, int b) {
        return Math.max(Math.abs((a & 7) - (b & 7)), Math.abs((a >> 3) - (b >> 3)));
    }
}
