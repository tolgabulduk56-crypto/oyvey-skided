package dev.ultimatechess.core.coach;

import dev.ultimatechess.core.chess.Attacks;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.San;
import dev.ultimatechess.core.chess.Squares;
import dev.ultimatechess.core.engine.See;
import java.util.ArrayList;
import java.util.List;

/** Recognises tactical motifs created by a move and measures material along engine lines. */
public final class Tactics {
    /** Motifs with the short name and the beginner definition used by the coach. */
    public enum Motif {
        CHECKMATE("checkmate", "Checkmate means the king is attacked and cannot escape."),
        MATE_THREAT("mate threat", "A mate threat forces the opponent to react, because the next move would end the game."),
        DOUBLE_CHECK("double check", "In a double check two pieces attack the king at once, so the king has to move."),
        DISCOVERED_CHECK("discovered check", "A discovered check happens when a piece steps aside and reveals a check from the piece behind it."),
        FORK("fork", "A fork is one piece attacking two or more targets at the same time."),
        SKEWER("skewer", "A skewer attacks a valuable piece; when it moves away, the piece behind it is lost."),
        PIN("pin", "A pinned piece cannot move without exposing a more valuable piece behind it."),
        DISCOVERED_ATTACK("discovered attack", "A discovered attack happens when a piece steps aside and reveals an attack from the piece behind it."),
        HANGING_PIECE("undefended piece", "A hanging piece is a piece that can be taken for free."),
        REMOVES_DEFENDER("removal of the defender", "Removing the defender means capturing the piece that protects another one."),
        TRAPPED_PIECE("trapped piece", "A trapped piece is attacked and has no safe square to go to."),
        PROMOTION("promotion", "A pawn that reaches the last rank becomes a queen, which usually decides the game."),
        BACK_RANK("back-rank mate", "A back-rank mate happens when the king is stuck behind its own pawns.");

        private final String label;
        private final String definition;

        Motif(String label, String definition) {
            this.label = label;
            this.definition = definition;
        }

        public String label() {
            return label;
        }

        public String definition() {
            return definition;
        }
    }

    /**
     * One recognised motif.
     *
     * @param actor   square of the piece that executes it
     * @param targets affected enemy squares
     */
    public record Finding(Motif motif, int actor, List<Integer> targets) {
    }

    /** Material outcome of a line, in centipawns from one side's point of view. */
    public record Swing(int value, int lostType, int lostSquare, int wonType, int wonSquare) {
    }

    private Tactics() {
    }

    /** Motifs created by a legal move, most important first. */
    public static List<Finding> of(Position before, int move) {
        List<Finding> out = new ArrayList<>();
        Position after = before.copy();
        after.make(move);
        int them = after.sideToMove();
        int us = them ^ 1;
        int to = Move.to(move);
        int king = after.kingSquare(them);
        long checkers = after.checkers();
        if (checkers != 0 && !after.hasLegalMoves()) {
            if (isBackRankMate(after, them, checkers)) {
                out.add(new Finding(Motif.BACK_RANK, to, List.of(king)));
            }
            out.add(new Finding(Motif.CHECKMATE, to, List.of(king)));
            return out;
        }
        if ((checkers & checkers - 1) != 0) {
            out.add(new Finding(Motif.DOUBLE_CHECK, to, List.of(king)));
        } else if (checkers != 0 && (checkers & 1L << to) == 0 && !before.isCastling(move)) {
            out.add(new Finding(Motif.DISCOVERED_CHECK, Long.numberOfTrailingZeros(checkers), List.of(king)));
        }
        int victim = before.capturedType(move);
        if (victim > Position.PAWN && See.evaluate(before, move) >= See.VALUE[victim] - 20) {
            out.add(new Finding(Motif.HANGING_PIECE, to, List.of(to)));
        }
        if (Move.promotion(move) != 0) {
            out.add(new Finding(Motif.PROMOTION, to, List.of(to)));
        }
        boolean safe = !canBeTakenProfitably(after, to);
        if (safe) {
            List<Integer> targets = forkTargets(after, to, us);
            if (targets.size() >= 2) {
                out.add(new Finding(Motif.FORK, to, targets));
            }
            lineTactics(before, after, move, us, out);
        }
        discoveredAttacks(before, after, move, us, out);
        if (victim != 0) {
            List<Integer> loose = new ArrayList<>();
            long defended = before.attacksFrom(to) & before.pieces(them) & ~before.piecesOfType(Position.PAWN);
            while (defended != 0) {
                int sq = Long.numberOfTrailingZeros(defended);
                defended &= defended - 1;
                if (after.at(sq) != 0 && Position.typeOf(after.at(sq)) != Position.KING
                        && See.threatOn(before, sq, us) == 0 && See.threatOn(after, sq, us) > 0) {
                    loose.add(sq);
                }
            }
            if (!loose.isEmpty()) {
                out.add(new Finding(Motif.REMOVES_DEFENDER, to, loose));
            }
        }
        long pieces = after.pieces(them) & ~after.piecesOfType(Position.PAWN) & ~after.piecesOfType(Position.KING);
        while (pieces != 0) {
            int sq = Long.numberOfTrailingZeros(pieces);
            pieces &= pieces - 1;
            if (See.threatOn(after, sq, us) > 0 && isTrapped(after, sq)) {
                out.add(new Finding(Motif.TRAPPED_PIECE, to, List.of(sq)));
                break;
            }
        }
        if (checkers == 0 && threatensMate(after)) {
            out.add(new Finding(Motif.MATE_THREAT, to, List.of(king)));
        }
        return out;
    }

    /** Whether the side to move could legally capture on a square and come out ahead. */
    public static boolean canBeTakenProfitably(Position pos, int sq) {
        for (int m : pos.legalMoves()) {
            if (Move.to(m) == sq && See.evaluate(pos, m) > 0) {
                return true;
            }
        }
        return false;
    }

    private static List<Integer> forkTargets(Position after, int from, int us) {
        int type = Position.typeOf(after.at(from));
        long attacked = after.attacksFrom(from) & after.pieces(us ^ 1);
        List<Integer> targets = new ArrayList<>();
        while (attacked != 0) {
            int sq = Long.numberOfTrailingZeros(attacked);
            attacked &= attacked - 1;
            int target = Position.typeOf(after.at(sq));
            if (target == Position.KING || target != Position.PAWN
                    && (See.VALUE[target] > See.VALUE[type] + 50 || isUndefended(after, sq))) {
                targets.add(sq);
            }
        }
        targets.sort((a, b) -> See.VALUE[Position.typeOf(after.at(b))] - See.VALUE[Position.typeOf(after.at(a))]);
        return targets;
    }

    public static boolean isUndefended(Position pos, int sq) {
        int owner = Position.colorOf(pos.at(sq));
        return (pos.attackersTo(sq, pos.occupied()) & pos.pieces(owner)) == 0;
    }

    private static void lineTactics(Position before, Position after, int move, int us, List<Finding> out) {
        int to = Move.to(move);
        int type = Position.typeOf(after.at(to));
        if (type != Position.BISHOP && type != Position.ROOK && type != Position.QUEEN) {
            return;
        }
        long occ = after.occupied();
        long first = Attacks.piece(type, to, occ) & after.pieces(us ^ 1);
        while (first != 0) {
            int front = Long.numberOfTrailingZeros(first);
            first &= first - 1;
            if ((Attacks.line(Move.from(move), front) & 1L << to) != 0 && before.at(front) != 0
                    && Position.typeOf(before.at(Move.from(move))) == type) {
                continue; // merely moved along a line that already existed
            }
            long behind = Attacks.piece(type, to, occ ^ 1L << front) & ~Attacks.piece(type, to, occ)
                    & Attacks.line(to, front) & after.pieces(us ^ 1);
            if (behind == 0) {
                continue;
            }
            int back = Long.numberOfTrailingZeros(behind);
            int a = Position.typeOf(after.at(front));
            int b = Position.typeOf(after.at(back));
            int slider = See.VALUE[type];
            if (a != Position.KING && a != Position.PAWN && (b == Position.KING || See.VALUE[b] > See.VALUE[a] && See.VALUE[b] > slider)) {
                out.add(new Finding(Motif.PIN, to, List.of(front, back)));
            } else if ((a == Position.KING || See.VALUE[a] > See.VALUE[b] && See.VALUE[a] > slider) && b != Position.PAWN
                    && (isUndefended(after, back) || See.VALUE[b] > slider)) {
                out.add(new Finding(Motif.SKEWER, to, List.of(front, back)));
            }
        }
    }

    private static void discoveredAttacks(Position before, Position after, int move, int us, List<Finding> out) {
        int to = Move.to(move);
        long sliders = after.pieces(us) & (after.piecesOfType(Position.BISHOP) | after.piecesOfType(Position.ROOK)
                | after.piecesOfType(Position.QUEEN)) & ~(1L << to);
        while (sliders != 0) {
            int s = Long.numberOfTrailingZeros(sliders);
            sliders &= sliders - 1;
            if (before.at(s) != after.at(s)) {
                continue; // the rook that just castled
            }
            int type = Position.typeOf(after.at(s));
            long fresh = Attacks.piece(type, s, after.occupied()) & ~Attacks.piece(type, s, before.occupied())
                    & after.pieces(us ^ 1) & ~after.piecesOfType(Position.PAWN) & ~after.piecesOfType(Position.KING);
            while (fresh != 0) {
                int target = Long.numberOfTrailingZeros(fresh);
                fresh &= fresh - 1;
                if (See.VALUE[Position.typeOf(after.at(target))] > See.VALUE[type] || isUndefended(after, target)) {
                    out.add(new Finding(Motif.DISCOVERED_ATTACK, s, List.of(target)));
                }
            }
        }
    }

    /** The piece belongs to the side to move and every move of it (and every capture) still loses it. */
    private static boolean isTrapped(Position pos, int sq) {
        int type = Position.typeOf(pos.at(sq));
        int us = pos.sideToMove();
        if (pos.inCheck()) {
            return false;
        }
        for (int m : pos.legalMoves()) {
            if (Move.from(m) != sq) {
                continue;
            }
            int gained = See.VALUE[pos.capturedType(m)];
            pos.make(m);
            int lost = See.threatOn(pos, Move.to(m), us ^ 1);
            pos.unmake();
            if (gained - lost > -See.VALUE[type] / 2) {
                return false;
            }
        }
        return true;
    }

    /** The side that just moved would mate in one if the opponent passed. */
    public static boolean threatensMate(Position pos) {
        if (pos.inCheck()) {
            return false;
        }
        Position p = pos.copy();
        p.makeNull();
        return mateInOne(p) != Move.NONE;
    }

    /** A move that mates immediately, or {@link Move#NONE}. */
    public static int mateInOne(Position pos) {
        for (int m : pos.legalMoves()) {
            pos.make(m);
            boolean mate = pos.isCheckmate();
            pos.unmake();
            if (mate) {
                return m;
            }
        }
        return Move.NONE;
    }

    private static boolean isBackRankMate(Position after, int loser, long checkers) {
        int king = after.kingSquare(loser);
        if (Squares.relativeRank(loser, king) != 0 || (checkers & checkers - 1) != 0) {
            return false;
        }
        int checker = Long.numberOfTrailingZeros(checkers);
        int type = Position.typeOf(after.at(checker));
        if (type != Position.ROOK && type != Position.QUEEN || Squares.rank(checker) != Squares.rank(king)) {
            return false;
        }
        long front = Attacks.king(king) & (loser == Position.WHITE ? 0xFF00L : 0xFF000000000000L);
        return Long.bitCount(front & after.pieces(loser)) >= 2;
    }

    /**
     * Follows a line and reports the material won or lost by {@code side} once the captures stop.
     * The most valuable uncompensated losses are remembered for the explanation.
     */
    public static Swing follow(Position start, List<Integer> line, int side, int maxPlies) {
        Position p = start.copy();
        int balance = 0;
        int lostType = 0;
        int lostSquare = -1;
        int wonType = 0;
        int wonSquare = -1;
        int settled = 0;
        int plies = Math.min(maxPlies, line.size());
        for (int i = 0; i < plies; i++) {
            int m = line.get(i);
            int victim = p.capturedType(m);
            int promo = Move.promotion(m);
            int gain = See.VALUE[victim] + (promo != 0 ? See.VALUE[promo] - See.VALUE[Position.PAWN] : 0);
            boolean ours = p.sideToMove() == side;
            balance += ours ? gain : -gain;
            if (victim != 0) {
                if (ours && See.VALUE[victim] > See.VALUE[wonType]) {
                    wonType = victim;
                    wonSquare = Move.to(m);
                } else if (!ours && See.VALUE[victim] > See.VALUE[lostType]) {
                    lostType = victim;
                    lostSquare = Move.to(m);
                }
            }
            p.make(m);
            // Only trust the balance when nothing is left hanging on the capture square.
            int hanging = victim != 0 || promo != 0 ? See.threatOn(p, Move.to(m), p.sideToMove()) : 0;
            settled = balance + (p.sideToMove() == side ? hanging : -hanging);
        }
        return new Swing(settled, lostType, lostSquare, wonType, wonSquare);
    }

    /** "the knight on f6" */
    public static String pieceAt(Position pos, int sq) {
        return "the " + San.pieceName(Position.typeOf(pos.at(sq))) + " on " + Squares.name(sq);
    }

    /** "the king on e8 and the rook on a8" */
    public static String list(Position pos, List<Integer> squares) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < squares.size(); i++) {
            sb.append(i == 0 ? "" : i == squares.size() - 1 ? " and " : ", ").append(pieceAt(pos, squares.get(i)));
        }
        return sb.toString();
    }

    /** Verb phrase for a finding, e.g. "forks the king on e8 and the rook on a8". */
    public static String describe(Finding f, Position after) {
        return switch (f.motif()) {
            case CHECKMATE -> "delivers checkmate";
            case BACK_RANK -> "mates on the back rank";
            case MATE_THREAT -> "threatens checkmate";
            case DOUBLE_CHECK -> "gives a double check";
            case DISCOVERED_CHECK -> "uncovers a check from " + pieceAt(after, f.actor());
            case FORK -> "forks " + list(after, f.targets());
            case SKEWER -> "skewers " + pieceAt(after, f.targets().get(0)) + ", with " + pieceAt(after, f.targets().get(1)) + " behind it";
            case PIN -> "pins " + pieceAt(after, f.targets().get(0)) + " to the " + San.pieceName(Position.typeOf(after.at(f.targets().get(1))));
            case DISCOVERED_ATTACK -> "uncovers an attack on " + pieceAt(after, f.targets().get(0));
            case HANGING_PIECE -> "takes an undefended piece";
            case REMOVES_DEFENDER -> "removes the defender of " + pieceAt(after, f.targets().get(0));
            case TRAPPED_PIECE -> "traps " + pieceAt(after, f.targets().get(0));
            case PROMOTION -> "promotes a pawn";
        };
    }
}
