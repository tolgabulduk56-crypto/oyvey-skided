package dev.ultimatechess.core.chess;

/**
 * Moves are plain ints: from (bits 0-5), to (6-11), promotion piece type (12-14).
 * Castling is encoded as the king's two-square move and en passant as the pawn's diagonal move.
 */
public final class Move {
    public static final int NONE = 0;

    private Move() {
    }

    public static int of(int from, int to) {
        return from | to << 6;
    }

    public static int of(int from, int to, int promotion) {
        return from | to << 6 | promotion << 12;
    }

    public static int from(int move) {
        return move & 63;
    }

    public static int to(int move) {
        return move >>> 6 & 63;
    }

    public static int promotion(int move) {
        return move >>> 12 & 7;
    }

    public static String uci(int move) {
        if (move == NONE) {
            return "0000";
        }
        String s = Squares.name(from(move)) + Squares.name(to(move));
        int promo = promotion(move);
        return promo == 0 ? s : s + "  nbrq".charAt(promo);
    }

    /** Parses the coordinates only; use {@link Position#parseUci} to check legality. */
    static int parseCoordinates(String uci) {
        if (uci == null || uci.length() < 4 || uci.length() > 5) {
            return NONE;
        }
        int from = Squares.parse(uci.substring(0, 2));
        int to = Squares.parse(uci.substring(2, 4));
        if (from < 0 || to < 0) {
            return NONE;
        }
        int promo = 0;
        if (uci.length() == 5) {
            promo = "  nbrq".indexOf(Character.toLowerCase(uci.charAt(4)));
            if (promo < 2) {
                return NONE;
            }
        }
        return of(from, to, promo);
    }
}
