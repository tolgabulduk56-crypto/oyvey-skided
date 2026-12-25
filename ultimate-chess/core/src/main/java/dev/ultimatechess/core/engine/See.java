package dev.ultimatechess.core.engine;

import dev.ultimatechess.core.chess.Attacks;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;

/** Static exchange evaluation: who wins material when both sides keep recapturing on one square. */
public final class See {
    /** Conventional piece values in centipawns, indexed by piece type. */
    public static final int[] VALUE = {0, 100, 320, 330, 500, 950, 20_000};

    private See() {
    }

    /** Material balance of a move for the side making it, after the best sequence of recaptures. */
    public static int evaluate(Position pos, int move) {
        int from = Move.from(move);
        int to = Move.to(move);
        int side = pos.sideToMove();
        int promo = Move.promotion(move);
        int[] gain = new int[32];
        int depth = 0;
        gain[0] = VALUE[pos.capturedType(move)];
        int onSquare = VALUE[Position.typeOf(pos.at(from))];
        if (promo != 0) {
            gain[0] += VALUE[promo] - VALUE[Position.PAWN];
            onSquare = VALUE[promo];
        }
        long occ = pos.occupied() & ~(1L << from);
        if (pos.isEnPassant(move)) {
            occ &= ~(1L << (to ^ 8));
        }
        occ |= 1L << to;
        return resolve(pos, to, side ^ 1, onSquare, occ, gain, depth);
    }

    /**
     * What {@code attacker} can win by starting a capture sequence on an occupied square (never
     * negative, because capturing is optional).
     */
    public static int threatOn(Position pos, int sq, int attacker) {
        int victim = pos.at(sq);
        if (victim == 0 || Position.colorOf(victim) == attacker) {
            return 0;
        }
        long occ = pos.occupied();
        long attackers = pos.attackersTo(sq, occ) & pos.pieces(attacker);
        int from = leastValuable(pos, attackers);
        if (from < 0) {
            return 0;
        }
        if (Position.typeOf(pos.at(from)) == Position.KING
                && (pos.attackersTo(sq, occ & ~(1L << from)) & pos.pieces(attacker ^ 1) & ~(1L << sq)) != 0) {
            return 0;
        }
        int[] gain = new int[32];
        gain[0] = VALUE[Position.typeOf(victim)];
        return Math.max(0, resolve(pos, sq, attacker ^ 1, VALUE[Position.typeOf(pos.at(from))], occ & ~(1L << from), gain, 0));
    }

    private static int resolve(Position pos, int sq, int side, int onSquare, long occ, int[] gain, int depth) {
        while (true) {
            long attackers = pos.attackersTo(sq, occ) & occ & pos.pieces(side) & ~(1L << sq);
            int from = leastValuable(pos, attackers);
            if (from < 0 || depth >= 30) {
                break;
            }
            int type = Position.typeOf(pos.at(from));
            if (type == Position.KING && (pos.attackersTo(sq, occ & ~(1L << from)) & occ & pos.pieces(side ^ 1) & ~(1L << sq)) != 0) {
                break; // the king may not capture a defended piece
            }
            depth++;
            gain[depth] = onSquare - gain[depth - 1];
            onSquare = VALUE[type];
            occ &= ~(1L << from);
            side ^= 1;
        }
        while (depth > 0) {
            gain[depth - 1] = -Math.max(-gain[depth - 1], gain[depth]);
            depth--;
        }
        return gain[0];
    }

    private static int leastValuable(Position pos, long attackers) {
        if (attackers == 0) {
            return -1;
        }
        for (int type = Position.PAWN; type <= Position.KING; type++) {
            long b = attackers & pos.piecesOfType(type);
            if (b != 0) {
                return Long.numberOfTrailingZeros(b);
            }
        }
        return -1;
    }

    /** Whether a piece is attacked and would be lost (at least partly) if the opponent captured it now. */
    public static boolean isHanging(Position pos, int sq) {
        int piece = pos.at(sq);
        return piece != 0 && Position.typeOf(piece) != Position.KING && threatOn(pos, sq, Position.colorOf(piece) ^ 1) > 0;
    }

    /** Squares attacked by {@code color}, with sliders blocked by the current occupancy. */
    public static long attackMap(Position pos, int color) {
        long result = 0;
        long occ = pos.occupied();
        long pieces = pos.pieces(color);
        while (pieces != 0) {
            int sq = Long.numberOfTrailingZeros(pieces);
            pieces &= pieces - 1;
            int type = Position.typeOf(pos.at(sq));
            result |= type == Position.PAWN ? Attacks.pawn(color, sq) : Attacks.piece(type, sq, occ);
        }
        return result;
    }
}
