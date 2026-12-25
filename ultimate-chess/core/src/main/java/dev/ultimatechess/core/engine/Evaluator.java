package dev.ultimatechess.core.engine;

import dev.ultimatechess.core.chess.Attacks;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.Squares;

/**
 * Hand-written static evaluation. It drives the built-in engine and, through {@link #trace}, gives
 * the coach a breakdown of a position into concepts a human understands.
 */
public final class Evaluator {
    /** Concepts reported by {@link #trace}. */
    public enum Term {
        MATERIAL("material"),
        PIECE_PLACEMENT("piece placement"),
        PAWN_STRUCTURE("pawn structure"),
        PASSED_PAWNS("passed pawns"),
        MOBILITY("piece activity"),
        KING_SAFETY("king safety"),
        THREATS("threats"),
        SPACE("space");

        private final String label;

        Term(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** Per-term scores in centipawns, already blended for the current game phase. */
    public record Trace(int[] white, int[] black, int total) {
        /** Advantage of {@code color} for one concept. */
        public int advantage(Term term, int color) {
            int diff = white[term.ordinal()] - black[term.ordinal()];
            return color == Position.WHITE ? diff : -diff;
        }
    }

    private static final int[] MG = {0, 88, 325, 340, 480, 965, 0};
    private static final int[] EG = {0, 115, 305, 325, 530, 985, 0};
    private static final int[] PHASE = {0, 0, 1, 1, 2, 4, 0};
    private static final int[] PASSED_MG = {0, 4, 8, 18, 38, 70, 115, 0};
    private static final int[] PASSED_EG = {0, 12, 20, 38, 72, 125, 195, 0};
    private static final int[] MOBILITY_MG = {0, 0, 5, 5, 3, 1, 0};
    private static final int[] MOBILITY_EG = {0, 0, 4, 5, 5, 3, 0};
    private static final int[] MOBILITY_BASE = {0, 0, 4, 6, 7, 13, 0};
    private static final int[] KING_ATTACK = {0, 0, 22, 20, 38, 78, 0};
    private static final int[] KING_DANGER = new int[512];
    private static final long[] FILES = new long[8];
    private static final long[][] PASSED_MASK = new long[2][64];
    private static final long[] ADJACENT = new long[8];
    private static final int[][] PST_MG = new int[7][64];
    private static final int[][] PST_EG = new int[7][64];
    private static final long CENTER = 0x0000001818000000L;
    private static final long SPACE_FILES = 0x3C3C3C3C3C3C3C3CL;

    static {
        for (int f = 0; f < 8; f++) {
            FILES[f] = 0x0101010101010101L << f;
        }
        for (int f = 0; f < 8; f++) {
            ADJACENT[f] = (f > 0 ? FILES[f - 1] : 0) | (f < 7 ? FILES[f + 1] : 0);
        }
        for (int sq = 0; sq < 64; sq++) {
            long lanes = FILES[sq & 7] | ADJACENT[sq & 7];
            int r = sq >> 3;
            PASSED_MASK[Position.WHITE][sq] = r == 7 ? 0 : lanes & -1L << (r + 1) * 8;
            PASSED_MASK[Position.BLACK][sq] = r == 0 ? 0 : lanes & (1L << r * 8) - 1;
        }
        for (int i = 0; i < KING_DANGER.length; i++) {
            KING_DANGER[i] = Math.min(520, i * i / 210);
        }
        buildPieceSquareTables();
    }

    private Evaluator() {
    }

    private static void buildPieceSquareTables() {
        int[] pawnFile = {-6, -2, 0, 9, 9, 0, -2, -6};
        for (int sq = 0; sq < 64; sq++) {
            int f = sq & 7;
            int r = sq >> 3;
            // 0 at the edge, 3 in the center
            int cf = Math.min(f, 7 - f);
            int cr = Math.min(r, 7 - r);
            int center = cf + cr;
            PST_MG[Position.PAWN][sq] = pawnFile[f] * (r >= 2 && r <= 4 ? 2 : 1) + new int[]{0, 0, 2, 10, 20, 34, 60, 0}[r]
                    - (r == 1 && (f == 3 || f == 4) ? 18 : 0);
            PST_EG[Position.PAWN][sq] = new int[]{0, 0, 3, 10, 24, 50, 85, 0}[r];
            PST_MG[Position.KNIGHT][sq] = center * 9 - 32 + (r >= 3 && r <= 5 && cf >= 2 ? 10 : 0) - (r == 0 ? 10 : 0);
            PST_EG[Position.KNIGHT][sq] = center * 8 - 30;
            PST_MG[Position.BISHOP][sq] = center * 4 - 12 - (r == 0 ? 10 : 0) + (r == 1 && (f == 1 || f == 6) ? 12 : 0);
            PST_EG[Position.BISHOP][sq] = center * 4 - 12;
            PST_MG[Position.ROOK][sq] = (cf - 1) * 4 + (r == 6 ? 14 : 0) + (r == 0 && (f == 3 || f == 4) ? 6 : 0);
            PST_EG[Position.ROOK][sq] = r >= 5 ? 8 : 0;
            PST_MG[Position.QUEEN][sq] = center * 2 - 6 - (r >= 2 && r <= 4 ? 4 : 0);
            PST_EG[Position.QUEEN][sq] = center * 7 - 22;
            int shelter = switch (f) {
                case 0, 7 -> 18;
                case 1, 6 -> 30;
                case 2 -> 14;
                case 3, 4 -> -6;
                default -> -8;
            };
            PST_MG[Position.KING][sq] = r == 0 ? shelter : r == 1 ? shelter / 2 - 22 : -30 - r * 14;
            PST_EG[Position.KING][sq] = center * 11 - 34;
        }
    }

    /** Game phase from 24 (all pieces) down to 0 (pawn ending). */
    public static int phase(Position pos) {
        int phase = 0;
        for (int type = Position.KNIGHT; type <= Position.QUEEN; type++) {
            phase += PHASE[type] * Long.bitCount(pos.piecesOfType(type));
        }
        return Math.min(24, phase);
    }

    /** Evaluation in centipawns relative to the side to move. */
    public static int evaluate(Position pos) {
        int white = compute(pos, null, null);
        return (pos.sideToMove() == Position.WHITE ? white : -white) + 12;
    }

    public static Trace trace(Position pos) {
        int[] white = new int[Term.values().length];
        int[] black = new int[Term.values().length];
        int total = compute(pos, white, black);
        return new Trace(white, black, total);
    }

    private static int compute(Position pos, int[] traceWhite, int[] traceBlack) {
        int phase = phase(pos);
        long[] pawnAttacks = {pawnAttacks(pos, Position.WHITE), pawnAttacks(pos, Position.BLACK)};
        int white = side(pos, Position.WHITE, phase, pawnAttacks, traceWhite);
        int black = side(pos, Position.BLACK, phase, pawnAttacks, traceBlack);
        int score = white - black;
        // Drawish material: without pawns, a small material edge is hard to convert.
        int stronger = score > 0 ? Position.WHITE : Position.BLACK;
        if (pos.pieces(stronger, Position.PAWN) == 0) {
            int diff = nonPawnMaterial(pos, stronger) - nonPawnMaterial(pos, stronger ^ 1);
            if (diff < 400) {
                score /= 4;
            }
        } else if (phase <= 6 && oppositeBishopsOnly(pos)) {
            score = score * 5 / 8;
        }
        return score;
    }

    private static boolean oppositeBishopsOnly(Position pos) {
        long bishops = pos.piecesOfType(Position.BISHOP);
        return Long.bitCount(bishops) == 2 && (pos.piecesOfType(Position.KNIGHT) | pos.piecesOfType(Position.ROOK)
                | pos.piecesOfType(Position.QUEEN)) == 0 && pos.count(Position.WHITE, Position.BISHOP) == 1
                && Squares.isLight(Long.numberOfTrailingZeros(bishops)) != Squares.isLight(63 - Long.numberOfLeadingZeros(bishops));
    }

    private static int nonPawnMaterial(Position pos, int color) {
        int total = 0;
        for (int type = Position.KNIGHT; type <= Position.QUEEN; type++) {
            total += MG[type] * pos.count(color, type);
        }
        return total;
    }

    private static long pawnAttacks(Position pos, int color) {
        long pawns = pos.pieces(color, Position.PAWN);
        return color == Position.WHITE
                ? (pawns & ~FILES[0]) << 7 | (pawns & ~FILES[7]) << 9
                : (pawns & ~FILES[0]) >>> 9 | (pawns & ~FILES[7]) >>> 7;
    }

    private static int side(Position pos, int us, int phase, long[] pawnAttacks, int[] trace) {
        int them = us ^ 1;
        int flip = us == Position.WHITE ? 0 : 56;
        long occ = pos.occupied();
        long own = pos.pieces(us);
        long ownPawns = pos.pieces(us, Position.PAWN);
        long enemyPawns = pos.pieces(them, Position.PAWN);
        int king = pos.kingSquare(us);
        int enemyKing = pos.kingSquare(them);
        long enemyZone = Attacks.king(enemyKing) | 1L << enemyKing;
        long safeArea = ~own & ~pawnAttacks[them] | pos.pieces(them);

        int materialMg = 0;
        int materialEg = 0;
        int placementMg = 0;
        int placementEg = 0;
        int mobilityMg = 0;
        int mobilityEg = 0;
        int danger = 0;
        int attackers = 0;

        for (int type = Position.PAWN; type <= Position.KING; type++) {
            long pieces = pos.pieces(us, type);
            int count = Long.bitCount(pieces);
            materialMg += MG[type] * count;
            materialEg += EG[type] * count;
            while (pieces != 0) {
                int sq = Long.numberOfTrailingZeros(pieces);
                pieces &= pieces - 1;
                placementMg += PST_MG[type][sq ^ flip];
                placementEg += PST_EG[type][sq ^ flip];
                if (type == Position.PAWN || type == Position.KING) {
                    continue;
                }
                long att = Attacks.piece(type, sq, occ);
                int free = Long.bitCount(att & safeArea) - MOBILITY_BASE[type];
                mobilityMg += free * MOBILITY_MG[type];
                mobilityEg += free * MOBILITY_EG[type];
                long zone = att & enemyZone;
                if (zone != 0) {
                    attackers++;
                    danger += KING_ATTACK[type] + 9 * Long.bitCount(zone);
                }
                int file = sq & 7;
                if (type == Position.ROOK) {
                    if ((FILES[file] & ownPawns) == 0) {
                        boolean open = (FILES[file] & enemyPawns) == 0;
                        mobilityMg += open ? 26 : 11;
                        mobilityEg += open ? 14 : 8;
                    }
                } else if (type == Position.KNIGHT || type == Position.BISHOP) {
                    int rel = Squares.relativeRank(us, sq);
                    boolean outpost = rel >= 3 && rel <= 5 && (pawnAttacks[us] & 1L << sq) != 0
                            && (PASSED_MASK[us][sq] & ADJACENT[file] & enemyPawns) == 0;
                    if (outpost) {
                        placementMg += type == Position.KNIGHT ? 26 : 14;
                        placementEg += type == Position.KNIGHT ? 16 : 8;
                    }
                }
            }
        }
        if (pos.count(us, Position.BISHOP) >= 2) {
            materialMg += 26;
            materialEg += 48;
        }

        int structureMg = 0;
        int structureEg = 0;
        int passedMg = 0;
        int passedEg = 0;
        long pawns = ownPawns;
        while (pawns != 0) {
            int sq = Long.numberOfTrailingZeros(pawns);
            pawns &= pawns - 1;
            int file = sq & 7;
            int rel = Squares.relativeRank(us, sq);
            boolean isolated = (ownPawns & ADJACENT[file]) == 0;
            boolean doubled = (ownPawns & FILES[file] & PASSED_MASK[us][sq]) != 0;
            boolean supported = (pawnAttacks[us] & 1L << sq) != 0;
            if (isolated) {
                structureMg -= (FILES[file] & enemyPawns) == 0 ? 20 : 13;
                structureEg -= 16;
            }
            if (doubled) {
                structureMg -= 10;
                structureEg -= 22;
            }
            if (supported) {
                structureMg += 7;
                structureEg += 5;
            } else if (!isolated && (PASSED_MASK[them][sq] & ADJACENT[file] & ownPawns) == 0
                    && (pawnAttacks[them] & 1L << (us == Position.WHITE ? sq + 8 : sq - 8)) != 0) {
                structureMg -= 10; // backward
                structureEg -= 10;
            }
            if ((PASSED_MASK[us][sq] & enemyPawns) == 0 && !doubled) {
                int mg = PASSED_MG[rel];
                int eg = PASSED_EG[rel];
                int stop = us == Position.WHITE ? sq + 8 : sq - 8;
                if (supported) {
                    mg += mg / 4;
                    eg += eg / 4;
                }
                if ((occ & 1L << stop) != 0) {
                    eg -= eg / 4;
                    mg -= mg / 4;
                }
                eg += (Squares.distance(enemyKing, stop) * 5 - Squares.distance(king, stop) * 3) * Math.max(0, rel - 2);
                passedMg += mg;
                passedEg += eg;
            }
        }

        // King safety: this side's penalty for its own shelter, minus the danger it inflicts is
        // credited to the attacker so that both numbers stay readable in the trace.
        int shelter = 0;
        int kf = king & 7;
        int kr = Squares.relativeRank(us, king);
        if (kr <= 2) {
            for (int f = Math.max(0, kf - 1); f <= Math.min(7, kf + 1); f++) {
                long ahead = FILES[f] & ownPawns;
                boolean near = false;
                boolean far = false;
                while (ahead != 0) {
                    int p = Long.numberOfTrailingZeros(ahead);
                    ahead &= ahead - 1;
                    int d = Squares.relativeRank(us, p) - kr;
                    near |= d == 1;
                    far |= d == 2;
                }
                shelter += near ? 10 : far ? 4 : (FILES[f] & enemyPawns) == 0 ? -26 : -16;
            }
        } else {
            shelter -= 28;
        }
        boolean enemyHasQueen = pos.pieces(them, Position.QUEEN) != 0;
        if (!enemyHasQueen) {
            shelter /= 3;
        }
        int attack = 0;
        if (attackers >= 2 || attackers == 1 && danger > 100) {
            danger += attackers * 14;
            if (pos.pieces(us, Position.QUEEN) == 0) {
                danger /= 2;
            }
            attack = KING_DANGER[Math.min(KING_DANGER.length - 1, danger)];
        }

        int threatsMg = 0;
        int threatsEg = 0;
        long enemyPieces = pos.pieces(them) & ~enemyPawns & ~pos.pieces(them, Position.KING);
        long byPawn = pawnAttacks[us] & enemyPieces;
        threatsMg += 42 * Long.bitCount(byPawn);
        threatsEg += 32 * Long.bitCount(byPawn);
        long majors = pos.pieces(them, Position.ROOK) | pos.pieces(them, Position.QUEEN);
        long minors = pos.pieces(us, Position.KNIGHT) | pos.pieces(us, Position.BISHOP);
        while (minors != 0) {
            int sq = Long.numberOfTrailingZeros(minors);
            minors &= minors - 1;
            int hit = Long.bitCount(Attacks.piece(Position.typeOf(pos.at(sq)), sq, occ) & majors);
            threatsMg += 24 * hit;
            threatsEg += 20 * hit;
        }

        int spaceMg = 0;
        if (phase >= 14) {
            long area = SPACE_FILES & (us == Position.WHITE ? 0x00000000FFFFFF00L : 0x00FFFFFF00000000L);
            spaceMg = 2 * Long.bitCount(area & ~ownPawns & ~pawnAttacks[them]) + 8 * Long.bitCount(CENTER & ownPawns)
                    + 4 * Long.bitCount(CENTER & pawnAttacks[us]);
        }

        int material = blend(materialMg, materialEg, phase);
        int placement = blend(placementMg, placementEg, phase);
        int structure = blend(structureMg, structureEg, phase);
        int passed = blend(passedMg, passedEg, phase);
        int mobility = blend(mobilityMg, mobilityEg, phase);
        int kingSafety = blend(shelter + attack, attack / 6, phase);
        int threats = blend(threatsMg, threatsEg, phase);
        int space = blend(spaceMg, 0, phase);
        if (trace != null) {
            trace[Term.MATERIAL.ordinal()] = material;
            trace[Term.PIECE_PLACEMENT.ordinal()] = placement;
            trace[Term.PAWN_STRUCTURE.ordinal()] = structure;
            trace[Term.PASSED_PAWNS.ordinal()] = passed;
            trace[Term.MOBILITY.ordinal()] = mobility;
            trace[Term.KING_SAFETY.ordinal()] = kingSafety;
            trace[Term.THREATS.ordinal()] = threats;
            trace[Term.SPACE.ordinal()] = space;
        }
        return material + placement + structure + passed + mobility + kingSafety + threats + space;
    }

    private static int blend(int mg, int eg, int phase) {
        return (mg * phase + eg * (24 - phase)) / 24;
    }

    /** Mask of the squares in front of a pawn, on its own and adjacent files. */
    public static long passedMask(int color, int sq) {
        return PASSED_MASK[color][sq];
    }

    public static long fileMask(int file) {
        return FILES[file];
    }

    public static long adjacentFiles(int file) {
        return ADJACENT[file];
    }
}
