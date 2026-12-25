package dev.ultimatechess.core.coach;

import dev.ultimatechess.core.analysis.GamePhase;
import dev.ultimatechess.core.chess.Attacks;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.San;
import dev.ultimatechess.core.chess.Squares;
import dev.ultimatechess.core.engine.Evaluator;
import dev.ultimatechess.core.engine.See;
import java.util.ArrayList;
import java.util.List;

/** Explains the idea of a move as a verb phrase: "develops the knight and attacks the pawn on e5". */
public final class MoveDescriber {
    private static final long CENTER = 0x0000001818000000L;

    private MoveDescriber() {
    }

    public static String describe(Position before, int move) {
        List<String> ideas = ideas(before, move);
        return ideas.size() == 1 ? ideas.get(0) : ideas.get(0) + " and " + ideas.get(1);
    }

    /** One or two verb phrases, the most important idea first. */
    static List<String> ideas(Position before, int move) {
        List<String> out = new ArrayList<>();
        Position after = before.copy();
        after.make(move);
        int us = before.sideToMove();
        int from = Move.from(move);
        int to = Move.to(move);
        int type = Position.typeOf(before.at(from));
        String piece = San.pieceName(type);
        List<Tactics.Finding> findings = Tactics.of(before, move);
        for (Tactics.Finding f : findings) {
            boolean covered = f.motif() == Tactics.Motif.CHECKMATE && !out.isEmpty();
            if (!covered && f.motif() != Tactics.Motif.HANGING_PIECE) {
                add(out, Tactics.describe(f, after));
            }
        }
        if (before.isCastling(move)) {
            add(out, "castles, bringing the king to safety");
        }
        captures(before, after, move, out);
        if (after.inCheck() && findings.stream().noneMatch(f -> f.motif() == Tactics.Motif.CHECKMATE || f.motif() == Tactics.Motif.FORK)) {
            add(out, "gives check");
        }
        rescue(before, after, move, us, out);
        threats(before, after, move, us, out);

        GamePhase phase = GamePhase.of(before);
        int homeRank = Squares.relativeRank(us, from);
        if (phase == GamePhase.OPENING && homeRank == 0 && (type == Position.KNIGHT || type == Position.BISHOP)) {
            add(out, "develops the " + piece);
        }
        if (type == Position.PAWN) {
            pawnIdeas(before, after, move, us, phase, out);
        } else if (type == Position.ROOK) {
            long file = Evaluator.fileMask(Squares.file(to));
            boolean ownPawn = (file & after.pieces(us, Position.PAWN)) != 0;
            boolean enemyPawn = (file & after.pieces(us ^ 1, Position.PAWN)) != 0;
            if (Squares.relativeRank(us, to) == 6 && homeRank != 6) {
                add(out, "brings the rook to the seventh rank");
            } else if (!ownPawn && Squares.file(from) != Squares.file(to)) {
                add(out, (enemyPawn ? "places the rook on the half-open " : "takes control of the open ") + (char) ('a' + Squares.file(to)) + "-file");
            }
        } else if (type == Position.KING && phase == GamePhase.ENDGAME && centrality(to) > centrality(from)) {
            add(out, "activates the king");
        }
        if (out.size() < 2 && type != Position.PAWN && type != Position.KING && (after.attacksFrom(to) & CENTER) != 0
                && Long.bitCount(after.attacksFrom(to) & CENTER) > Long.bitCount(before.attacksFrom(from) & CENTER)) {
            add(out, "increases the control over the center");
        }
        if (out.isEmpty()) {
            int gain = Long.bitCount(after.attacksFrom(to)) - Long.bitCount(before.attacksFrom(from));
            add(out, type == Position.KING ? "repositions the king"
                    : type == Position.PAWN ? "improves the pawn structure"
                    : gain > 1 ? "gives the " + piece + " more active squares" : "repositions the " + piece);
        }
        return out;
    }

    private static void add(List<String> out, String idea) {
        if (out.size() < 2 && !out.contains(idea)) {
            out.add(idea);
        }
    }

    private static int centrality(int sq) {
        int f = Squares.file(sq);
        int r = Squares.rank(sq);
        return Math.min(f, 7 - f) + Math.min(r, 7 - r);
    }

    private static void captures(Position before, Position after, int move, List<String> out) {
        int victim = before.capturedType(move);
        if (victim == 0) {
            return;
        }
        int gain = See.evaluate(before, move);
        String target = San.pieceName(victim);
        int last = before.lastMove();
        boolean recapture = last != Move.NONE && Move.to(last) == Move.to(move) && before.historySize() > 0;
        if (recapture && gain >= 0) {
            add(out, "recaptures on " + Squares.name(Move.to(move)));
        } else if (gain >= See.VALUE[victim] - 20) {
            add(out, "wins " + article(target));
        } else if (gain > 60) {
            add(out, "wins material by taking the " + target);
        } else if (gain >= -40) {
            int own = Position.typeOf(before.at(Move.from(move)));
            add(out, own == victim ? "trades " + plural(target) : "exchanges the " + San.pieceName(own) + " for the " + target);
        } else {
            add(out, "sacrifices the " + San.pieceName(Position.typeOf(before.at(Move.from(move)))) + " for the " + target);
        }
    }

    /** The move saves one of the player's own pieces. */
    private static void rescue(Position before, Position after, int move, int us, List<String> out) {
        int from = Move.from(move);
        int to = Move.to(move);
        if (Position.typeOf(before.at(from)) != Position.KING && See.threatOn(before, from, us ^ 1) > 0 && See.threatOn(after, to, us ^ 1) == 0
                && before.capturedType(move) == 0) {
            add(out, "moves the " + San.pieceName(Position.typeOf(before.at(from))) + " out of danger");
            return;
        }
        long own = after.pieces(us) & ~(1L << to) & ~after.piecesOfType(Position.KING);
        while (own != 0) {
            int sq = Long.numberOfTrailingZeros(own);
            own &= own - 1;
            if (before.at(sq) == after.at(sq) && See.threatOn(before, sq, us ^ 1) > 0 && See.threatOn(after, sq, us ^ 1) == 0) {
                add(out, "protects " + Tactics.pieceAt(after, sq));
                return;
            }
        }
    }

    private static void threats(Position before, Position after, int move, int us, List<String> out) {
        if (out.size() >= 2) {
            return;
        }
        int to = Move.to(move);
        long attacked = after.attacksFrom(to) & after.pieces(us ^ 1) & ~after.piecesOfType(Position.KING);
        int best = -1;
        while (attacked != 0) {
            int sq = Long.numberOfTrailingZeros(attacked);
            attacked &= attacked - 1;
            if (See.threatOn(after, sq, us) > 0 && See.threatOn(before, sq, us) == 0
                    && (best < 0 || See.VALUE[Position.typeOf(after.at(sq))] > See.VALUE[Position.typeOf(after.at(best))])) {
                best = sq;
            }
        }
        if (best >= 0 && !Tactics.canBeTakenProfitably(after, to)) {
            add(out, "attacks " + Tactics.pieceAt(after, best));
        }
    }

    private static void pawnIdeas(Position before, Position after, int move, int us, GamePhase phase, List<String> out) {
        int to = Move.to(move);
        long bit = 1L << to;
        if ((Evaluator.passedMask(us, to) & after.pieces(us ^ 1, Position.PAWN)) == 0 && Squares.relativeRank(us, to) >= 3) {
            add(out, before.capturedType(move) != 0 ? "creates a passed pawn" : "advances the passed pawn");
        } else if ((bit & CENTER) != 0) {
            add(out, "claims space in the center");
        } else if (phase == GamePhase.OPENING && (Attacks.pawn(us, to) & CENTER) != 0) {
            add(out, "supports the center");
        } else if (phase == GamePhase.OPENING && Squares.relativeRank(us, to) == 2 && (Squares.file(to) == 1 || Squares.file(to) == 6)) {
            add(out, "prepares to develop the bishop to the long diagonal");
        } else {
            int king = after.kingSquare(us);
            if (Squares.relativeRank(us, king) == 0 && Math.abs(Squares.file(king) - Squares.file(to)) <= 1 && Squares.relativeRank(us, to) == 2) {
                add(out, "gives the king an escape square");
            } else if (Squares.relativeRank(us, to) >= 3) {
                add(out, "gains space on the " + (Squares.file(to) < 4 ? "queenside" : "kingside"));
            }
        }
    }

    static String article(String noun) {
        return ("aeiou".indexOf(noun.charAt(0)) >= 0 ? "an " : "a ") + noun;
    }

    static String plural(String noun) {
        return noun + "s";
    }
}
