package dev.ultimatechess.core.chess;

/**
 * Pre-computed attack tables. Squares are indexed a1 = 0, b1 = 1 ... h8 = 63.
 * Sliding attacks use hyperbola quintessence, which needs no large magic tables.
 */
public final class Attacks {
    private static final long[] KNIGHT = new long[64];
    private static final long[] KING = new long[64];
    private static final long[][] PAWN = new long[2][64];
    private static final long[] FILE_MASK = new long[64];
    private static final long[] DIAG_MASK = new long[64];
    private static final long[] ANTI_MASK = new long[64];
    private static final byte[] RANK_ATTACKS = new byte[64 * 8];
    private static final long[][] BETWEEN = new long[64][64];
    private static final long[][] LINE = new long[64][64];

    static {
        int[][] knightSteps = {{1, 2}, {2, 1}, {2, -1}, {1, -2}, {-1, -2}, {-2, -1}, {-2, 1}, {-1, 2}};
        for (int sq = 0; sq < 64; sq++) {
            int f = sq & 7;
            int r = sq >> 3;
            for (int[] s : knightSteps) {
                KNIGHT[sq] |= bit(f + s[0], r + s[1]);
            }
            for (int df = -1; df <= 1; df++) {
                for (int dr = -1; dr <= 1; dr++) {
                    if (df != 0 || dr != 0) {
                        KING[sq] |= bit(f + df, r + dr);
                    }
                }
            }
            PAWN[Position.WHITE][sq] = bit(f - 1, r + 1) | bit(f + 1, r + 1);
            PAWN[Position.BLACK][sq] = bit(f - 1, r - 1) | bit(f + 1, r - 1);
            for (int i = 1; i < 8; i++) {
                FILE_MASK[sq] |= bit(f, r + i) | bit(f, r - i);
                DIAG_MASK[sq] |= bit(f + i, r + i) | bit(f - i, r - i);
                ANTI_MASK[sq] |= bit(f + i, r - i) | bit(f - i, r + i);
            }
        }
        for (int occ = 0; occ < 64; occ++) {
            int full = occ << 1;
            for (int f = 0; f < 8; f++) {
                int att = 0;
                for (int i = f + 1; i < 8; i++) {
                    att |= 1 << i;
                    if ((full & 1 << i) != 0) {
                        break;
                    }
                }
                for (int i = f - 1; i >= 0; i--) {
                    att |= 1 << i;
                    if ((full & 1 << i) != 0) {
                        break;
                    }
                }
                RANK_ATTACKS[occ * 8 + f] = (byte) att;
            }
        }
        for (int a = 0; a < 64; a++) {
            for (int b = 0; b < 64; b++) {
                long ab = 1L << b;
                if (a == b) {
                    continue;
                }
                if ((rook(a, 0) & ab) != 0) {
                    BETWEEN[a][b] = rook(a, ab) & rook(b, 1L << a);
                    LINE[a][b] = (rook(a, 0) & rook(b, 0)) | 1L << a | ab;
                } else if ((bishop(a, 0) & ab) != 0) {
                    BETWEEN[a][b] = bishop(a, ab) & bishop(b, 1L << a);
                    LINE[a][b] = (bishop(a, 0) & bishop(b, 0)) | 1L << a | ab;
                }
            }
        }
    }

    private Attacks() {
    }

    private static long bit(int file, int rank) {
        return file < 0 || file > 7 || rank < 0 || rank > 7 ? 0L : 1L << (rank * 8 + file);
    }

    public static long knight(int sq) {
        return KNIGHT[sq];
    }

    public static long king(int sq) {
        return KING[sq];
    }

    /** Squares attacked by a pawn of {@code color} standing on {@code sq}. */
    public static long pawn(int color, int sq) {
        return PAWN[color][sq];
    }

    private static long line(int sq, long occ, long mask) {
        long s = 1L << sq;
        long o = occ & mask;
        long forward = o - (s << 1);
        long reverse = Long.reverseBytes(Long.reverseBytes(o) - (Long.reverseBytes(s) << 1));
        return (forward ^ reverse) & mask;
    }

    public static long rook(int sq, long occ) {
        int shift = sq & 56;
        int inner = (int) (occ >>> (shift + 1)) & 63;
        long rank = (RANK_ATTACKS[inner * 8 + (sq & 7)] & 0xFFL) << shift;
        return rank | line(sq, occ, FILE_MASK[sq]);
    }

    public static long bishop(int sq, long occ) {
        return line(sq, occ, DIAG_MASK[sq]) | line(sq, occ, ANTI_MASK[sq]);
    }

    public static long queen(int sq, long occ) {
        return rook(sq, occ) | bishop(sq, occ);
    }

    /** Attacks of a non-pawn piece type. */
    public static long piece(int type, int sq, long occ) {
        return switch (type) {
            case Position.KNIGHT -> KNIGHT[sq];
            case Position.BISHOP -> bishop(sq, occ);
            case Position.ROOK -> rook(sq, occ);
            case Position.QUEEN -> queen(sq, occ);
            case Position.KING -> KING[sq];
            default -> 0L;
        };
    }

    /** Squares strictly between two aligned squares, or 0 when they do not share a line. */
    public static long between(int a, int b) {
        return BETWEEN[a][b];
    }

    /** The whole board line through two aligned squares (both included), or 0. */
    public static long line(int a, int b) {
        return LINE[a][b];
    }
}
