package dev.ultimatechess.core.coach;

import dev.ultimatechess.core.analysis.GamePhase;
import dev.ultimatechess.core.analysis.WinProbability;
import dev.ultimatechess.core.chess.Attacks;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.San;
import dev.ultimatechess.core.chess.Squares;
import dev.ultimatechess.core.engine.Evaluator;
import dev.ultimatechess.core.engine.Evaluator.Term;
import dev.ultimatechess.core.engine.Score;
import dev.ultimatechess.core.engine.SearchResult;
import dev.ultimatechess.core.engine.See;
import java.util.ArrayList;
import java.util.List;

/** Explains a position in words: who stands better, why, what is under attack and what to do next. */
public final class PositionExplainer {
    private PositionExplainer() {
    }

    /** @param search result for this position with at least one line, or null when no engine is available */
    public static List<Explanation.Section> explain(Position p, SearchResult search, CoachLevel level) {
        List<Explanation.Section> out = new ArrayList<>();
        int us = p.sideToMove();
        String side = San.sideName(us);
        if (search != null && !search.lines().isEmpty()) {
            Score white = us == Position.WHITE ? search.score() : search.score().negate();
            String text = WinProbability.verdict(WinProbability.of(white)) + (level.showsNumbers() ? " (" + white.format() + ")." : ".");
            out.add(new Explanation.Section("Who is better?", text + " It is " + side + "'s move."));
        }
        out.add(new Explanation.Section("Key features", String.join(" ", features(p, level))));
        String danger = threats(p, us);
        if (!danger.isEmpty()) {
            out.add(new Explanation.Section("Watch out", danger));
        }
        if (search != null && !search.lines().isEmpty()) {
            SearchResult.Line best = search.lines().get(0);
            String text = San.format(p, best.firstMove()) + " " + MoveDescriber.describe(p, best.firstMove()) + ".";
            if (level != CoachLevel.BEGINNER) {
                text += " Line: " + Lines.format(p, best.moves(), level.lineLength()) + ".";
            }
            out.add(new Explanation.Section("Best plan", text));
        }
        return out;
    }

    /** Hints without giving the move away: what to look for in this position. */
    public static String hint(Position p, int bestMove) {
        List<Tactics.Finding> findings = Tactics.of(p, bestMove);
        for (Tactics.Finding f : findings) {
            switch (f.motif()) {
                case CHECKMATE, BACK_RANK -> {
                    return "There is a checkmate in this position.";
                }
                case FORK, PIN, SKEWER, DISCOVERED_ATTACK, DISCOVERED_CHECK, DOUBLE_CHECK, TRAPPED_PIECE, REMOVES_DEFENDER -> {
                    return "Look for " + MoveDescriber.article(f.motif().label()) + ". " + f.motif().definition();
                }
                case HANGING_PIECE -> {
                    return "One of your opponent's pieces is not protected well enough.";
                }
                default -> {
                }
            }
        }
        int us = p.sideToMove();
        long own = p.pieces(us) & ~p.piecesOfType(Position.KING);
        while (own != 0) {
            int sq = Long.numberOfTrailingZeros(own);
            own &= own - 1;
            if (See.threatOn(p, sq, us ^ 1) > 80) {
                return "Your " + San.pieceName(Position.typeOf(p.at(sq))) + " on " + Squares.name(sq) + " is in danger.";
            }
        }
        if (p.isCastling(bestMove)) {
            return "Think about the safety of your king.";
        }
        if (p.capturedType(bestMove) != 0) {
            return "There is a useful capture.";
        }
        return "Try to improve your " + San.pieceName(Position.typeOf(p.at(bestMove & 63))) + ".";
    }

    private static List<String> features(Position p, CoachLevel level) {
        List<String> out = new ArrayList<>();
        int material = MoveExplainer.material(p, Position.WHITE) - MoveExplainer.material(p, Position.BLACK);
        out.add(Math.abs(material) < 60 ? "Material is equal."
                : San.sideName(material > 0 ? Position.WHITE : Position.BLACK) + " is ahead by " + materialText(Math.abs(material)) + ".");
        Evaluator.Trace t = Evaluator.trace(p);
        GamePhase phase = GamePhase.of(p);
        for (int color = 0; color < 2; color++) {
            String name = San.sideName(color);
            if (t.advantage(Term.KING_SAFETY, color) > 35 && phase != GamePhase.ENDGAME) {
                out.add(San.sideName(color ^ 1) + "'s king is less safe.");
            }
            if (t.advantage(Term.MOBILITY, color) > 30) {
                out.add(name + "'s pieces are more active.");
            }
            if (t.advantage(Term.SPACE, color) > 18 && level != CoachLevel.BEGINNER) {
                out.add(name + " controls more space.");
            }
            List<String> passed = new ArrayList<>();
            List<String> isolated = new ArrayList<>();
            long pawns = p.pieces(color, Position.PAWN);
            for (long b = pawns; b != 0; b &= b - 1) {
                int sq = Long.numberOfTrailingZeros(b);
                if ((Evaluator.passedMask(color, sq) & p.pieces(color ^ 1, Position.PAWN)) == 0) {
                    passed.add(Squares.name(sq));
                } else if ((Evaluator.adjacentFiles(Squares.file(sq)) & pawns) == 0) {
                    isolated.add(Squares.name(sq));
                }
            }
            if (!passed.isEmpty()) {
                out.add(name + " has " + (passed.size() == 1 ? "a passed pawn on " + passed.get(0) : "passed pawns on " + String.join(", ", passed)) + ".");
            }
            if (!isolated.isEmpty() && level != CoachLevel.BEGINNER) {
                out.add(name + (isolated.size() == 1 ? "'s pawn on " + isolated.get(0) + " is isolated." : " has isolated pawns on " + String.join(", ", isolated) + "."));
            }
            if (p.count(color, Position.BISHOP) == 2 && p.count(color ^ 1, Position.BISHOP) < 2 && level != CoachLevel.BEGINNER) {
                out.add(name + " has the bishop pair.");
            }
            if (phase == GamePhase.OPENING) {
                long home = color == Position.WHITE ? 0xFFL : 0xFFL << 56;
                int asleep = Long.bitCount((p.pieces(color, Position.KNIGHT) | p.pieces(color, Position.BISHOP)) & home);
                if (asleep >= 2 && p.fullmoveNumber() > 3) {
                    out.add(name + " still has " + asleep + " undeveloped minor pieces.");
                }
            }
        }
        for (int f = 2; f <= 5 && level != CoachLevel.BEGINNER; f++) {
            if ((Evaluator.fileMask(f) & p.piecesOfType(Position.PAWN)) == 0 && phase != GamePhase.ENDGAME) {
                out.add("The " + (char) ('a' + f) + "-file is open: a good place for rooks.");
                break;
            }
        }
        if (out.size() == 1) {
            out.add("Both sides are equally developed; the plan matters more than tactics here.");
        }
        return out.size() > 6 ? out.subList(0, 6) : out;
    }

    private static String materialText(int cp) {
        int pawns = Math.max(1, Math.round(cp / 100f));
        return pawns == 1 ? "a pawn" : pawns + " points of material";
    }

    private static String threats(Position p, int us) {
        List<String> own = new ArrayList<>();
        List<String> theirs = new ArrayList<>();
        for (int sq = 0; sq < 64; sq++) {
            int piece = p.at(sq);
            if (piece == 0 || Position.typeOf(piece) == Position.KING || !See.isHanging(p, sq)) {
                continue;
            }
            (Position.colorOf(piece) == us ? own : theirs).add(San.pieceName(Position.typeOf(piece)) + " on " + Squares.name(sq));
        }
        StringBuilder sb = new StringBuilder();
        if (p.inCheck()) {
            sb.append("The king is in check. ");
        } else if (Tactics.threatensMate(p)) {
            sb.append("The opponent threatens checkmate! ");
        }
        if (!own.isEmpty()) {
            sb.append("Under attack: ").append(String.join(", ", own.size() > 3 ? own.subList(0, 3) : own)).append(". ");
        }
        if (!theirs.isEmpty()) {
            sb.append("Targets you can attack: ").append(String.join(", ", theirs.size() > 3 ? theirs.subList(0, 3) : theirs)).append('.');
        }
        return sb.toString().trim();
    }

    /** Squares next to the king that are attacked; used by the enhanced visibility overlay. */
    public static long kingZoneAttacks(Position p, int color) {
        return Attacks.king(p.kingSquare(color)) & See.attackMap(p, color ^ 1);
    }
}
