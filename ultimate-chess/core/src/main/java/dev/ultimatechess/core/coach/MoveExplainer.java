package dev.ultimatechess.core.coach;

import dev.ultimatechess.core.analysis.GamePhase;
import dev.ultimatechess.core.analysis.MoveClass;
import dev.ultimatechess.core.analysis.MoveReview;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.San;
import dev.ultimatechess.core.chess.Squares;
import dev.ultimatechess.core.engine.Evaluator;
import dev.ultimatechess.core.engine.Evaluator.Term;
import dev.ultimatechess.core.engine.Score;
import dev.ultimatechess.core.engine.See;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Turns engine output into an explanation a human can learn from: what happened, why it matters,
 * what was better and how to recognise the situation next time.
 */
public final class MoveExplainer {
    /** Intermediate result: the habit behind a mistake and the facts supporting it. */
    record Diagnosis(Weakness weakness, String what, String why, String better, Tactics.Motif motif, String goal) {
    }

    private static final Set<Tactics.Motif> TACTICAL = Set.of(Tactics.Motif.FORK, Tactics.Motif.PIN, Tactics.Motif.SKEWER,
            Tactics.Motif.DISCOVERED_ATTACK, Tactics.Motif.DISCOVERED_CHECK, Tactics.Motif.DOUBLE_CHECK, Tactics.Motif.REMOVES_DEFENDER,
            Tactics.Motif.TRAPPED_PIECE, Tactics.Motif.MATE_THREAT, Tactics.Motif.PROMOTION);

    private MoveExplainer() {
    }

    /** @param before position in which the move was played, ideally with its history */
    public static Explanation explain(Position before, MoveReview r, CoachLevel level) {
        return r.type().isError() ? explainError(before, r, level) : explainGood(before, r, level);
    }

    // ---------------------------------------------------------- good moves

    private static Explanation explainGood(Position before, MoveReview r, CoachLevel level) {
        String idea = MoveDescriber.describe(before, r.move());
        String text = switch (r.type()) {
            case BRILLIANT -> brilliantText(before, r, level);
            case GREAT -> "The only good move! It " + idea + ". Every alternative was clearly worse"
                    + (level.showsNumbers() && r.alternatives().size() > 1
                    ? " (next best: " + Lines.san(before, r.alternatives().get(1).line().get(0)) + ", " + r.alternatives().get(1).score().format() + ")." : ".");
            case BOOK -> r.opening() != null ? "A book move. This is the " + r.opening() + "." : "A known opening move. It " + idea + ".";
            case BEST -> r.forced() ? "The only legal move." : "The best move. It " + idea + ".";
            case EXCELLENT -> "An excellent move. It " + idea + ".";
            default -> "A good move. It " + idea + "." + (level == CoachLevel.BEGINNER ? "" : " " + r.bestSan() + " was slightly more precise.");
        };
        List<Explanation.Section> sections = new ArrayList<>();
        if (level.showsNumbers() && !r.reply().isEmpty() && r.type() != MoveClass.BOOK) {
            Position after = before.copy();
            after.make(r.move());
            sections.add(new Explanation.Section("Expected continuation", Lines.format(after, r.reply(), level.lineLength())
                    + "  (" + r.played().format() + ")"));
        }
        return new Explanation(r.type(), text, sections, null, null);
    }

    private static String brilliantText(Position before, MoveReview r, CoachLevel level) {
        Position after = before.copy();
        after.make(r.move());
        int offeredSquare = -1;
        int offered = 0;
        for (int reply : after.legalMoves()) {
            int gain = See.evaluate(after, reply);
            if (after.capturedType(reply) != 0 && gain > offered) {
                offered = gain;
                offeredSquare = Move.to(reply);
            }
        }
        String piece = offeredSquare < 0 ? "material" : "the " + San.pieceName(Position.typeOf(after.at(offeredSquare)));
        String text = "A brilliant sacrifice! You offer " + piece;
        if (r.played().isWinningMate()) {
            text += ", and there is no defense against checkmate.";
        } else {
            text += ", but taking it does not help: your position is " + (r.winPlayed() >= 0.8 ? "winning." : "at least as good as before.");
        }
        return level == CoachLevel.BEGINNER || r.reply().isEmpty() ? text
                : text + " Main line: " + Lines.format(after, r.reply(), level.lineLength()) + ".";
    }

    // ------------------------------------------------------------- mistakes

    private static Explanation explainError(Position before, MoveReview r, CoachLevel level) {
        Diagnosis d = diagnose(before, r, level);
        List<Explanation.Section> s = new ArrayList<>();
        s.add(new Explanation.Section("What happened", d.what()));
        s.add(new Explanation.Section("Why it was " + (r.type() == MoveClass.MISS ? "a missed chance" : "a mistake"), d.why() + numbers(r, level)));
        s.add(new Explanation.Section("The best move", bestMove(before, r, level)));
        s.add(new Explanation.Section("Why it is better", d.better()));
        String recognition = d.weakness().recognition();
        if (level == CoachLevel.BEGINNER && d.motif() != null) {
            recognition = d.motif().definition() + " " + recognition;
        }
        s.add(new Explanation.Section("How to spot it next time", recognition));
        Exercise exercise = exercise(before, r, d);
        s.add(new Explanation.Section("Training exercise", exercise.prompt()));
        return new Explanation(r.type(), headline(r, d), s, d.weakness(), exercise);
    }

    private static String headline(MoveReview r, Diagnosis d) {
        return switch (r.type()) {
            case MISS -> r.san() + " misses an opportunity. " + d.what();
            case BLUNDER -> r.san() + " is a blunder. " + d.what();
            case MISTAKE -> r.san() + " is a mistake. " + d.what();
            default -> r.san() + " is an inaccuracy. " + d.what();
        };
    }

    private static String numbers(MoveReview r, CoachLevel level) {
        return switch (level) {
            case ADVANCED -> " The evaluation drops from " + r.best().format() + " to " + r.played().format() + ".";
            case EXPERT -> String.format(java.util.Locale.ROOT, " [%s \u2192 %s, win chance %.0f%% \u2192 %.0f%%]", r.best().format(), r.played().format(),
                    r.winBest() * 100, r.winPlayed() * 100);
            default -> "";
        };
    }

    private static String bestMove(Position before, MoveReview r, CoachLevel level) {
        String line = Lines.format(before, r.bestLine(), level.lineLength());
        return switch (level) {
            case BEGINNER -> "The best move was " + r.bestSan() + ".";
            case INTERMEDIATE -> "The best move was " + r.bestSan() + ". A possible continuation: " + line + ".";
            case ADVANCED, EXPERT -> {
                StringBuilder sb = new StringBuilder(r.bestSan()).append(" (").append(r.best().format()).append("): ").append(line).append('.');
                if (level == CoachLevel.EXPERT && r.alternatives().size() > 1) {
                    MoveReview.Alternative second = r.alternatives().get(1);
                    sb.append(" Also possible: ").append(Lines.format(before, second.line(), 5)).append(" (").append(second.score().format()).append(").");
                }
                yield sb.toString();
            }
        };
    }

    private static Exercise exercise(Position before, MoveReview r, Diagnosis d) {
        List<Integer> accepted = new ArrayList<>();
        accepted.add(r.bestMove());
        double best = r.alternatives().isEmpty() ? r.winBest() : dev.ultimatechess.core.analysis.WinProbability.of(r.alternatives().get(0).score());
        for (MoveReview.Alternative a : r.alternatives()) {
            int m = a.line().get(0);
            if (m != r.move() && !accepted.contains(m) && best - dev.ultimatechess.core.analysis.WinProbability.of(a.score()) < 0.03) {
                accepted.add(m);
            }
        }
        String prompt = San.sideName(r.side()) + " to move: find a move that " + d.goal() + ".";
        return new Exercise(before.toFen(), prompt, r.bestLine(), accepted, d.weakness());
    }

    /** Works out the concrete reason behind an error. */
    static Diagnosis diagnose(Position before, MoveReview r, CoachLevel level) {
        int us = r.side();
        Position after = before.copy();
        after.make(r.move());
        List<Integer> playedLine = new ArrayList<>();
        playedLine.add(r.move());
        playedLine.addAll(r.reply());
        String bestIdea = MoveDescriber.describe(before, r.bestMove());
        String better = r.bestSan() + " " + bestIdea + ".";

        if (r.played().isLosingMate() && !r.best().isLosingMate()) {
            return allowedMate(after, r, level, better);
        }
        if (r.best().isWinningMate() && !r.played().isWinningMate()) {
            int n = r.best().mateIn();
            String what = n <= 1 ? "You missed checkmate in one move." : "You missed a forced checkmate in " + n + " moves.";
            return new Diagnosis(Weakness.MISSED_MATE, what,
                    "Your move " + MoveDescriber.describe(before, r.move()) + ", but the game could have been over"
                            + (r.winPlayed() > 0.85 ? ", even though you are still winning." : "."),
                    (n <= 1 ? r.bestSan() + " is checkmate." : r.bestSan() + " starts the mating attack: "
                            + Lines.format(before, r.bestLine(), Math.max(level.lineLength(), Math.min(5, 2 * n - 1))) + "."),
                    Tactics.Motif.CHECKMATE, n <= 1 ? "checkmates immediately" : "forces checkmate in " + n);
        }
        Tactics.Swing lost = Tactics.follow(before, playedLine, us, 9);
        Tactics.Swing gained = Tactics.follow(before, r.bestLine(), us, 9);
        if (lost.value() <= -80 && gained.value() - lost.value() >= 80 && !r.reply().isEmpty()) {
            return materialLoss(before, after, r, lost, better);
        }
        if (gained.value() >= 80 && gained.value() - Math.max(0, lost.value()) >= 80) {
            return missedGain(before, r, gained, level);
        }
        return positional(before, after, r, playedLine, better);
    }

    private static Diagnosis allowedMate(Position after, MoveReview r, CoachLevel level, String better) {
        int n = Math.max(1, r.played().mateIn());
        String reply = r.reply().isEmpty() ? "the next move" : Lines.san(after, r.reply().get(0));
        boolean backRank = false;
        if (!r.reply().isEmpty()) {
            Position p = after.copy();
            for (int i = 0; i < r.reply().size(); i++) {
                if (p.sideToMove() != r.side()) {
                    for (Tactics.Finding f : Tactics.of(p, r.reply().get(i))) {
                        backRank |= f.motif() == Tactics.Motif.BACK_RANK;
                    }
                }
                p.make(r.reply().get(i));
            }
        }
        String why = n == 1 ? reply + " is checkmate."
                : "Your opponent can force mate in " + n + ", starting with " + reply + ": " + Lines.format(after, r.reply(), Math.max(3, level.lineLength())) + ".";
        if (backRank) {
            why += " Your king is trapped behind its own pawns.";
        }
        return new Diagnosis(Weakness.ALLOWED_MATE, "This move allows a forced checkmate.", why,
                better + " It keeps your king out of the mating net.", backRank ? Tactics.Motif.BACK_RANK : Tactics.Motif.CHECKMATE,
                "stops the checkmate");
    }

    private static Diagnosis materialLoss(Position before, Position after, MoveReview r, Tactics.Swing lost, String better) {
        int us = r.side();
        int reply = r.reply().get(0);
        int target = Move.to(reply);
        String replySan = Lines.san(after, reply);
        String price = materialName(-lost.value(), lost.lostType());
        if (better.contains(" repositions ")) {
            better = r.bestSan() + " keeps your material safe.";
        }
        boolean takes = after.capturedType(reply) != 0 && See.evaluate(after, reply) > 40;
        if (takes) {
            int square = after.isEnPassant(reply) ? target ^ 8 : target;
            String victim = "your " + San.pieceName(Position.typeOf(after.at(square)));
            if (square == Move.to(r.move())) {
                boolean loose = Tactics.isUndefended(after, square);
                String what = before.capturedType(r.move()) != 0
                        ? "The capture on " + Squares.name(square) + " does not work."
                        : "You moved " + victim + " to a square where it can be taken.";
                String why = "After " + replySan + " you lose " + price + ", because the " + San.pieceName(Position.typeOf(after.at(square)))
                        + (loose ? " on " + Squares.name(square) + " is not protected." : " is attacked by a less valuable piece.");
                return new Diagnosis(Weakness.HANGING_PIECES, what, why, better, Tactics.Motif.HANGING_PIECE, "keeps all your pieces safe");
            }
            if (See.threatOn(before, square, us ^ 1) > 0) {
                return new Diagnosis(Weakness.HANGING_PIECES, "You left " + victim + " on " + Squares.name(square) + " undefended.",
                        "It was already under attack, and " + r.san() + " does nothing about it. After " + replySan + " you lose " + price + ".",
                        better, Tactics.Motif.HANGING_PIECE, "deals with the threat");
            }
            if ((before.attacksFrom(Move.from(r.move())) & 1L << square) != 0) {
                return new Diagnosis(Weakness.HANGING_PIECES, "You moved away the defender of " + victim + " on " + Squares.name(square) + ".",
                        "The " + San.pieceName(Position.typeOf(before.at(Move.from(r.move())))) + " was protecting it. Now " + replySan + " wins " + price + ".",
                        better, Tactics.Motif.REMOVES_DEFENDER, "keeps everything protected");
            }
        }
        int moved = Move.to(r.move());
        int type = Position.typeOf(after.at(moved));
        if (type != Position.KING && type != Position.PAWN && See.threatOn(after, moved, us ^ 1) > 100 && lost.lostType() == type) {
            return new Diagnosis(Weakness.HANGING_PIECES, "Your " + San.pieceName(type) + " on " + Squares.name(moved) + " can simply be taken.",
                    "You lose " + price + ". Even stronger for your opponent is " + Lines.format(after, r.reply(), 3) + ".",
                    better, Tactics.Motif.HANGING_PIECE, "keeps all your pieces safe");
        }
        Tactics.Finding finding = mainFinding(after, reply, -lost.value());
        if (finding != null) {
            Position end = after.copy();
            end.make(reply);
            return new Diagnosis(Weakness.ALLOWED_TACTICS, "You overlooked " + MoveDescriber.article(finding.motif().label()) + ".",
                    "Your opponent has " + replySan + ", which " + Tactics.describe(finding, end) + ". You lose " + price + ".",
                    better + " It avoids the tactic.", finding.motif(), "avoids the " + finding.motif().label());
        }
        return new Diagnosis(Weakness.ALLOWED_TACTICS, "This move loses " + price + " by force.",
                "The refutation is " + Lines.format(after, r.reply(), 5) + ".", better, null, "does not lose material");
    }

    private static Diagnosis missedGain(Position before, MoveReview r, Tactics.Swing gained, CoachLevel level) {
        String prize = materialName(gained.value(), gained.wonType());
        Position p = before.copy();
        Tactics.Finding finding = null;
        String key = r.bestSan();
        String describes = null;
        // The decisive motif may come one or two moves into the combination.
        for (int i = 0; i < Math.min(5, r.bestLine().size()); i++) {
            int m = r.bestLine().get(i);
            if (p.sideToMove() == r.side()) {
                finding = mainFinding(p, m, gained.value());
                if (finding != null) {
                    Position end = p.copy();
                    end.make(m);
                    key = Lines.san(p, m);
                    describes = Tactics.describe(finding, end);
                    break;
                }
            }
            p.make(m);
        }
        String better;
        if (finding != null) {
            better = (key.equals(r.bestSan()) ? r.bestSan() + " " : r.bestSan() + " prepares " + key + ", which ") + describes + " and wins " + prize + ".";
        } else {
            better = r.bestSan() + " wins " + prize + (level == CoachLevel.BEGINNER ? "." : ": " + Lines.format(before, r.bestLine(), level.lineLength()) + ".");
        }
        String what = finding != null && TACTICAL.contains(finding.motif())
                ? "You missed " + MoveDescriber.article(finding.motif().label()) + " that wins " + prize + "."
                : "You missed a chance to win " + prize + ".";
        return new Diagnosis(Weakness.MISSED_TACTICS, what, "Your move " + MoveDescriber.describe(before, r.move())
                + ", but it lets the opportunity slip away.", better, finding == null ? null : finding.motif(), "wins " + prize);
    }

    /** The motif responsible for winning about {@code prize} centipawns, or null when nothing fits. */
    private static Tactics.Finding mainFinding(Position p, int move, int prize) {
        for (Tactics.Finding f : Tactics.of(p, move)) {
            if (!TACTICAL.contains(f.motif())) {
                continue;
            }
            boolean fits = false;
            for (int sq : f.targets()) {
                int type = Position.typeOf(p.at(sq));
                fits |= type == Position.KING || type == 0 || See.VALUE[type] <= prize + 250;
            }
            if (fits) {
                return f;
            }
        }
        return null;
    }

    // ----------------------------------------------------------- positional

    private static Diagnosis positional(Position before, Position after, MoveReview r, List<Integer> playedLine, String better) {
        int us = r.side();
        int from = Move.from(r.move());
        int to = Move.to(r.move());
        int type = Position.typeOf(before.at(from));
        int moveNumber = before.fullmoveNumber();
        long home = us == Position.WHITE ? 0xFFL : 0xFFL << 56;
        int undeveloped = Long.bitCount((before.pieces(us, Position.KNIGHT) | before.pieces(us, Position.BISHOP)) & home);

        if (moveNumber <= 9 && type == Position.QUEEN && undeveloped >= 2 && before.capturedType(r.move()) == 0) {
            return new Diagnosis(Weakness.EARLY_QUEEN, "You moved your queen while " + undeveloped + " of your minor pieces were still at home.",
                    "The queen can be chased by less valuable pieces, and every retreat costs you a move your opponent uses to develop.",
                    better, null, "develops your position");
        }
        if (type == Position.KING && !before.isCastling(r.move()) && before.castlingRights() != after.castlingRights()
                && r.phase() != GamePhase.ENDGAME && !before.inCheck()) {
            return new Diagnosis(Weakness.KING_SAFETY, "You moved your king and gave up the right to castle.",
                    "The king stays in the center, where it is easier to attack, and the rooks remain disconnected.", better, null, "keeps your king safe");
        }
        int victim = before.capturedType(r.move());
        boolean recaptured = !r.reply().isEmpty() && Move.to(r.reply().get(0)) == to;
        if (victim >= Position.KNIGHT && type >= Position.KNIGHT && recaptured) {
            int balance = material(before, us) - material(before, us ^ 1);
            String what;
            String why;
            if (type == Position.BISHOP && victim == Position.KNIGHT) {
                what = "You exchanged your bishop for a knight without a clear positional reason.";
                why = before.count(us, Position.BISHOP) == 2 ? "You give up the bishop pair, which is a lasting advantage in open positions."
                        : "The bishop was at least as useful as the knight, and the recapture improves your opponent's position.";
            } else if (balance <= -150) {
                what = "You traded " + MoveDescriber.plural(San.pieceName(victim)) + " while you were behind in material.";
                why = "Every trade brings your opponent closer to a winning endgame. Keep pieces on the board to create chances.";
            } else {
                what = "The exchange on " + Squares.name(to) + " helps your opponent.";
                why = "After the recapture your opponent's pieces are more active than before.";
            }
            return new Diagnosis(Weakness.BAD_TRADES, what, why, better, null, "keeps the better version of the position");
        }
        if (type == Position.PAWN && isShieldPawn(before, us, from) && r.phase() != GamePhase.ENDGAME) {
            return new Diagnosis(Weakness.KING_SAFETY, "You weakened the pawn shield in front of your king.",
                    "The squares around your king can no longer be protected by pawns, which makes an attack easier.", better, null, "does not weaken your king");
        }
        if (r.phase() == GamePhase.ENDGAME) {
            return endgame(before, r, better);
        }
        if (r.phase() == GamePhase.OPENING && moveNumber <= 12) {
            if (type != Position.PAWN && type != Position.KING && (1L << from & home) == 0 && undeveloped >= 2
                    && See.threatOn(before, from, us ^ 1) == 0) {
                return new Diagnosis(Weakness.OPENING_PRINCIPLES, "You moved the same piece again although " + undeveloped + " minor pieces are undeveloped.",
                        "Your opponent gets ahead in development and can start the first real threats.", better, null, "continues your development");
            }
            if (type == Position.PAWN && (Squares.file(from) == 0 || Squares.file(from) == 7)) {
                return new Diagnosis(Weakness.OPENING_PRINCIPLES, "You spent a move on a wing pawn.",
                        "It neither fights for the center nor develops a piece.", better, null, "helps your development");
            }
        }
        return structural(before, r, playedLine, better);
    }

    private static Diagnosis endgame(Position before, MoveReview r, String better) {
        int bestType = Position.typeOf(before.at(Move.from(r.bestMove())));
        String why = switch (bestType) {
            case Position.KING -> "In the endgame the king is a strong piece. Here it was needed right away.";
            case Position.PAWN -> "Pawn moves decide endgames, and this was the moment to act with your pawns.";
            case Position.ROOK -> "Rooks belong on active squares: behind passed pawns, on open files or cutting off the enemy king.";
            default -> "In simplified positions every tempo counts, and this move does not improve your position.";
        };
        return new Diagnosis(Weakness.ENDGAME_TECHNIQUE, "This was not the most accurate way to handle the endgame.", why, better, null,
                "makes progress in the endgame");
    }

    /** Compares both resulting positions concept by concept and names the biggest difference. */
    private static Diagnosis structural(Position before, MoveReview r, List<Integer> playedLine, String better) {
        int us = r.side();
        Evaluator.Trace played = Evaluator.trace(advance(before, playedLine, 5));
        Evaluator.Trace best = Evaluator.trace(advance(before, r.bestLine(), 5));
        Term worst = Term.MOBILITY;
        int biggest = 0;
        for (Term t : Term.values()) {
            int diff = best.advantage(t, us) - played.advantage(t, us);
            if (t != Term.MATERIAL && diff > biggest) {
                biggest = diff;
                worst = t;
            }
        }
        return switch (worst) {
            case KING_SAFETY -> new Diagnosis(Weakness.KING_SAFETY, "This move underestimates the safety of the kings.",
                    "Compared with the best move, your king ends up more exposed or your opponent's king gets off lightly.", better, null, "takes care of king safety");
            case PAWN_STRUCTURE -> new Diagnosis(Weakness.PAWN_STRUCTURE, "This move leaves you with the worse pawn structure.",
                    "You will have weak pawns that need to be defended for the rest of the game.", better, null, "keeps a healthy pawn structure");
            case PASSED_PAWNS -> new Diagnosis(Weakness.PAWN_STRUCTURE, "This move misjudges the passed pawns.",
                    "Passed pawns grow stronger with every trade, and your opponent profits more from them now.", better, null, "handles the passed pawns well");
            case SPACE -> new Diagnosis(Weakness.PIECE_ACTIVITY, "This move gives up space.",
                    "With less room your pieces step on each other's toes, while your opponent can maneuver freely.", better, null, "fights for space");
            case THREATS -> new Diagnosis(Weakness.ALLOWED_TACTICS, "This move hands the initiative to your opponent.",
                    "Your opponent gets to attack your pieces first, so you have to react instead of following your own plan.", better, null, "keeps the initiative");
            default -> new Diagnosis(Weakness.PIECE_ACTIVITY, "This move is too passive.",
                    "Your pieces have fewer useful squares than after the best move.", better, null, "activates your pieces");
        };
    }

    private static Position advance(Position start, List<Integer> line, int plies) {
        Position p = start.copy();
        for (int i = 0; i < Math.min(plies, line.size()); i++) {
            p.make(line.get(i));
        }
        return p;
    }

    private static boolean isShieldPawn(Position pos, int us, int sq) {
        int king = pos.kingSquare(us);
        int kf = Squares.file(king);
        boolean castled = Squares.relativeRank(us, king) == 0 && (kf <= 2 || kf >= 6);
        return castled && Math.abs(Squares.file(sq) - kf) <= 1 && Squares.relativeRank(us, sq) <= 2;
    }

    static int material(Position p, int color) {
        int total = 0;
        for (int type = Position.PAWN; type <= Position.QUEEN; type++) {
            total += See.VALUE[type] * p.count(color, type);
        }
        return total;
    }

    /** Names a material difference: "a pawn", "the exchange", "a knight", "a rook"... */
    static String materialName(int value, int mainType) {
        if (mainType >= Position.KNIGHT && Math.abs(See.VALUE[mainType] - value) <= 60) {
            return mainType == Position.QUEEN ? "the queen" : MoveDescriber.article(San.pieceName(mainType));
        }
        if (mainType == Position.ROOK && value >= 130 && value <= 230) {
            return "the exchange (a rook for a minor piece)";
        }
        if (value < 150) {
            return "a pawn";
        }
        if (value < 260) {
            return "two pawns";
        }
        if (value < 420) {
            return "a minor piece";
        }
        if (value < 750) {
            return "the equivalent of a rook";
        }
        return value < 1200 ? "the equivalent of a queen" : "decisive material";
    }

    /** Short verdict used in lists: "Best was Nf3 (+0.40)". */
    public static String bestHint(MoveReview r) {
        Score s = r.best();
        return "Best was " + r.bestSan() + " (" + s.format() + ")";
    }
}
