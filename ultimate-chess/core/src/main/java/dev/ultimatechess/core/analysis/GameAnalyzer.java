package dev.ultimatechess.core.analysis;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.San;
import dev.ultimatechess.core.engine.ChessEngine;
import dev.ultimatechess.core.engine.Score;
import dev.ultimatechess.core.engine.SearchRequest;
import dev.ultimatechess.core.engine.SearchResult;
import dev.ultimatechess.core.engine.See;
import dev.ultimatechess.core.opening.OpeningBook;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;

/**
 * Produces a {@link GameReport}. The method is documented in docs/ANALYSIS.md: every position is
 * searched with several lines, scores become win chances, and a move is judged by the win chance it
 * gives away compared with the best move.
 */
public final class GameAnalyzer {
    /** Search effort per position. */
    public enum Quality {
        FAST("Fast", 12, 400),
        STANDARD("Standard", 16, 1500),
        DEEP("Deep", 20, 6000);

        private final String label;
        private final int depth;
        private final long timeMillis;

        Quality(String label, int depth, long timeMillis) {
            this.label = label;
            this.depth = depth;
            this.timeMillis = timeMillis;
        }

        public String label() {
            return label;
        }

        public int depth() {
            return depth;
        }
    }

    // Win chance lost (0-1) at which a move falls into the next category.
    static final double EXCELLENT_LIMIT = 0.02;
    static final double GOOD_LIMIT = 0.05;
    static final double INACCURACY_LIMIT = 0.10;
    static final double MISTAKE_LIMIT = 0.20;
    private static final double ONLY_MOVE_GAP = 0.15;
    private static final int LINES = 3;
    private static final int CP_CAP = 1000;
    private static final SearchResult NOTHING = new SearchResult(List.of(), 0, 0);

    private GameAnalyzer() {
    }

    /**
     * Analyses a game; must run on an engine worker thread.
     *
     * @param progress  receives values from 0 to 1, may be null
     * @param cancelled polled between positions, may be null
     * @throws CancellationException when {@code cancelled} becomes true
     */
    public static GameReport analyze(ChessGame game, ChessEngine engine, Quality quality, DoubleConsumer progress, BooleanSupplier cancelled) {
        int n = game.size();
        List<Integer> moves = game.moves();
        SearchResult[] searches = new SearchResult[n + 1];
        Score[] scores = new Score[n + 1]; // side to move
        engine.newGame();
        // From the last position to the first one: what the engine learned about the rest of the game is still
        // in its hash table, so it does not overlook the point of a move that was played later.
        for (int i = n; i >= 0; i--) {
            if (cancelled != null && cancelled.getAsBoolean()) {
                throw new CancellationException();
            }
            Score terminal = terminalScore(game.positionAt(i), i == n ? game : null);
            if (terminal != null) {
                searches[i] = NOTHING;
                scores[i] = terminal;
            } else {
                searches[i] = engine.search(new SearchRequest(game.startFen(), moves.subList(0, i), quality.depth, quality.timeMillis, 0, LINES), null);
                scores[i] = i == n ? searches[i].score() : backUp(searches[i], moves.get(i), scores[i + 1]);
            }
            if (progress != null) {
                progress.accept((n - i + 1.0) / (n + 1));
            }
        }
        if (cancelled != null && cancelled.getAsBoolean()) {
            throw new CancellationException();
        }
        return build(game, engine.name(), quality.depth, searches, scores);
    }

    private static Score terminalScore(Position p, ChessGame finished) {
        if (!p.hasLegalMoves()) {
            return p.inCheck() ? Score.CHECKMATED : Score.EQUAL;
        }
        if (p.isInsufficientMaterial()) {
            return Score.EQUAL;
        }
        boolean ruleDraw = finished != null && finished.result() == GameResult.DRAW
                && (p.repetitions() >= 3 || p.halfmoveClock() >= 100);
        return ruleDraw ? Score.EQUAL : null;
    }

    /**
     * Judges only the last move of a running game; used for live coaching against the AI.
     *
     * @return null when no move has been played yet
     */
    public static MoveReview reviewLastMove(ChessGame game, ChessEngine engine, Quality quality) {
        int n = game.size();
        if (n == 0) {
            return null;
        }
        List<Integer> moves = game.moves();
        Position before = game.positionAt(n - 1);
        Score terminal = terminalScore(game.position(), game);
        SearchResult after = terminal != null ? NOTHING
                : engine.search(new SearchRequest(game.startFen(), moves, quality.depth, quality.timeMillis, 0, 1), null);
        SearchResult first = engine.search(new SearchRequest(game.startFen(), moves.subList(0, n - 1), quality.depth, quality.timeMillis, 0, LINES), null);
        boolean inBook = game.isStandardStart() && OpeningBook.get().isBook(before);
        return review(game, n - 1, before, first, after, terminal != null ? terminal : after.score(),
                GamePhase.of(before), inBook, null);
    }

    /**
     * The best score known for a position. The look at the next position says more about the move that was
     * played than the search one move earlier, so its score replaces the one of that move, as in a minimax tree.
     */
    private static Score backUp(SearchResult search, int move, Score next) {
        Score played = afterMove(next);
        Score other = bestOther(search, move);
        return other == null || played.value() >= other.value() ? played : other;
    }

    /** Score of the best line that starts with another move, or null. */
    private static Score bestOther(SearchResult search, int move) {
        for (SearchResult.Line l : search.lines()) {
            if (l.firstMove() != move) {
                return l.score();
            }
        }
        return null;
    }

    private static MoveReview review(ChessGame game, int ply, Position p, SearchResult search, SearchResult next, Score nextScore,
                                     GamePhase phase, boolean inBook, MoveReview previous) {
        OpeningBook book = OpeningBook.get();
        int move = game.plies().get(ply).move();
        Score played = afterMove(nextScore);
        Score other = bestOther(search, move);
        // Following the engine's first choice is never wrong, even when a later look likes it a little less.
        boolean isBest = other == null || move == search.bestMove() || played.value() >= other.value();
        Score best = isBest ? played : other;
        int bestMove = isBest ? move : search.bestMove();
        double winBest = WinProbability.of(best);
        double winPlayed = WinProbability.of(played);
        double loss = Math.max(0, winBest - winPlayed);
        int cpLoss = Math.max(0, cap(best) - cap(played));
        boolean forced = p.legalMoves().length == 1;

        Position after = p.copy();
        after.make(move);
        OpeningBook.Opening opening = inBook ? book.at(after) : null;
        MoveClass type = classify(p, after, move, other, best, played, loss, isBest, forced, inBook && book.isBook(after), previous);
        boolean critical = !forced && (type == MoveClass.BRILLIANT || type == MoveClass.GREAT || type.isSerious());
        List<Integer> continuation = new ArrayList<>(List.of(move));
        if (!next.lines().isEmpty()) {
            continuation.addAll(next.lines().get(0).moves());
        }
        MoveReview.Alternative own = new MoveReview.Alternative(played, trim(continuation, 10));
        List<MoveReview.Alternative> alternatives = new ArrayList<>();
        if (isBest) {
            alternatives.add(own);
        }
        for (SearchResult.Line l : search.lines()) {
            if (l.firstMove() != move) {
                alternatives.add(new MoveReview.Alternative(l.score(), trim(l.moves(), 10)));
            } else if (!isBest) {
                alternatives.add(own);
            }
        }
        if (!isBest) {
            alternatives.sort(Comparator.comparingInt(a -> -a.score().value()));
        }
        return new MoveReview(ply, move, game.plies().get(ply).san(), p.sideToMove(), type, best, played, winBest, winPlayed,
                cpLoss, WinProbability.moveAccuracy(winBest, winPlayed), bestMove, San.format(p, bestMove),
                trim(isBest ? continuation : search.lines().get(0).moves(), 12),
                next.lines().isEmpty() ? List.of() : trim(next.lines().get(0).moves(), 12),
                trim(alternatives, LINES), phase, forced, critical, opening == null ? null : opening.name());
    }

    private static GameReport build(ChessGame game, String engine, int depth, SearchResult[] searches, Score[] scores) {
        OpeningBook book = OpeningBook.get();
        GamePhase[] phases = GamePhase.split(game);
        List<MoveReview> reviews = new ArrayList<>();
        List<Score> whiteScores = new ArrayList<>();
        Position p = Position.fromFen(game.startFen());
        whiteScores.add(p.sideToMove() == Position.WHITE ? scores[0] : scores[0].negate());
        boolean inBook = game.isStandardStart();
        MoveReview previous = null;
        for (int i = 0; i < game.size(); i++) {
            previous = review(game, i, p, searches[i], searches[i + 1], scores[i + 1], phases[i], inBook, previous);
            reviews.add(previous);
            p.make(previous.move());
            inBook &= book.isBook(p);
            whiteScores.add(p.sideToMove() == Position.WHITE ? scores[i + 1] : scores[i + 1].negate());
        }
        OpeningBook.Opening opening = book.classify(game);
        int first = Position.fromFen(game.startFen()).sideToMove();
        return new GameReport(engine, depth, List.copyOf(reviews), List.copyOf(whiteScores),
                summarize(reviews, whiteScores, Position.WHITE, first), summarize(reviews, whiteScores, Position.BLACK, first),
                opening == null ? "" : opening.eco(), opening == null ? "" : opening.name());
    }

    private static <T> List<T> trim(List<T> line, int max) {
        return List.copyOf(line.size() > max ? line.subList(0, max) : line);
    }

    /** Converts the opponent's score after a move into the mover's score. */
    private static Score afterMove(Score opponent) {
        // "Opponent is mated in n" means that the mover needed n + 1 moves, counting the one just played.
        return opponent.isLosingMate() ? Score.mate(opponent.mateIn() + 1) : opponent.negate();
    }

    private static int cap(Score s) {
        return Math.max(-CP_CAP, Math.min(CP_CAP, s.value()));
    }

    private static MoveClass classify(Position before, Position after, int move, Score other, Score best, Score played,
                              double loss, boolean isBest, boolean forced, boolean inBook, MoveReview previous) {
        if (inBook && loss < INACCURACY_LIMIT) {
            return MoveClass.BOOK;
        }
        if (forced) {
            return MoveClass.BEST;
        }
        double winPlayed = WinProbability.of(played);
        double winBest = WinProbability.of(best);
        double alternative = other == null ? 0 : WinProbability.of(other);

        if (loss < EXCELLENT_LIMIT && winPlayed >= 0.45 && alternative < 0.97
                && offeredMaterial(before, after, move) >= 200) {
            return MoveClass.BRILLIANT;
        }
        if (isBest) {
            boolean recapture = before.historySize() > 0 && before.isCapture(move)
                    && Move.to(before.lastMove()) == Move.to(move) && See.evaluate(before, move) >= 0;
            boolean onlyMove = other != null && winBest - alternative >= ONLY_MOVE_GAP && winBest >= 0.35 && alternative < 0.85;
            boolean trivial = recapture || isObviousCapture(before, move) || after.isCheckmate();
            return onlyMove && !trivial ? MoveClass.GREAT : MoveClass.BEST;
        }
        boolean missedMate = best.isWinningMate() && best.mateIn() <= 6 && !played.isWinningMate();
        if (missedMate && winPlayed >= 0.5) {
            return MoveClass.MISS;
        }
        if (loss < EXCELLENT_LIMIT) {
            return MoveClass.EXCELLENT;
        }
        if (loss < GOOD_LIMIT) {
            return MoveClass.GOOD;
        }
        boolean opponentErred = previous != null && previous.winLoss() >= INACCURACY_LIMIT;
        if (loss >= INACCURACY_LIMIT && opponentErred && winBest >= 0.65 && winPlayed >= 0.40) {
            return MoveClass.MISS;
        }
        if (loss < INACCURACY_LIMIT) {
            return MoveClass.INACCURACY;
        }
        return loss < MISTAKE_LIMIT ? MoveClass.MISTAKE : MoveClass.BLUNDER;
    }

    /** Taking a completely undefended piece is not a "great" find. */
    private static boolean isObviousCapture(Position before, int move) {
        int victim = before.capturedType(move);
        return victim != 0 && See.evaluate(before, move) >= See.VALUE[victim];
    }

    /**
     * Material (in centipawns) the move puts at the opponent's disposal, net of what it captured.
     * Only pieces count: gambiting a pawn is never brilliant.
     */
    public static int offeredMaterial(Position before, Position after, int move) {
        int them = after.sideToMove();
        int us = them ^ 1;
        int gained = See.VALUE[before.capturedType(move)];
        int offered = 0;
        for (int reply : after.legalMoves()) {
            int target = Move.to(reply);
            int victim = after.at(target);
            if (victim == 0 || Position.colorOf(victim) != us || Position.typeOf(victim) == Position.PAWN) {
                continue;
            }
            offered = Math.max(offered, See.evaluate(after, reply));
        }
        return offered - gained;
    }

    // ------------------------------------------------------------- summary

    private static SideSummary summarize(List<MoveReview> reviews, List<Score> whiteScores, int side, int firstSide) {
        Map<MoveClass, Integer> counts = new EnumMap<>(MoveClass.class);
        int moves = 0;
        int best = 0;
        int missed = 0;
        long cpLoss = 0;
        for (MoveReview r : reviews) {
            if (r.side() != side) {
                continue;
            }
            moves++;
            counts.merge(r.type(), 1, Integer::sum);
            cpLoss += r.cpLoss();
            if (r.isBest()) {
                best++;
            }
            if (isMissedTactic(r)) {
                missed++;
            }
        }
        double[] weights = volatility(whiteScores);
        double accuracy = accuracy(reviews, weights, side, null);
        Map<GamePhase, Double> phases = new EnumMap<>(GamePhase.class);
        for (GamePhase phase : GamePhase.values()) {
            double a = accuracy(reviews, weights, side, phase);
            if (!Double.isNaN(a)) {
                phases.put(phase, a);
            }
        }
        int acpl = moves == 0 ? 0 : (int) Math.round((double) cpLoss / moves);
        return new SideSummary(Double.isNaN(accuracy) ? 100 : accuracy, acpl, counts, phases, moves, best, missed,
                performance(acpl, Double.isNaN(accuracy) ? 100 : accuracy, moves));
    }

    /** The best move won decisive material or mated by force, but another move was played. */
    static boolean isMissedTactic(MoveReview r) {
        if (r.isBest() || r.winLoss() < INACCURACY_LIMIT && !(r.best().isWinningMate() && !r.played().isWinningMate())) {
            return false;
        }
        return r.best().isWinningMate() || r.best().value() >= 200 && r.best().value() - r.played().value() >= 150;
    }

    /**
     * Standard deviation of the win chance around each move. Mistakes in sharp phases count more than
     * errors made when the game was already decided.
     */
    private static double[] volatility(List<Score> whiteScores) {
        int n = whiteScores.size() - 1;
        double[] win = new double[n + 1];
        for (int i = 0; i <= n; i++) {
            win[i] = WinProbability.of(whiteScores.get(i)) * 100;
        }
        int window = Math.max(2, Math.min(8, n / 10));
        double[] out = new double[Math.max(0, n)];
        for (int i = 0; i < n; i++) {
            int from = Math.max(0, Math.min(i + 2 - window, n + 1 - window));
            int to = Math.min(n + 1, from + window);
            double mean = 0;
            for (int k = from; k < to; k++) {
                mean += win[k];
            }
            mean /= to - from;
            double var = 0;
            for (int k = from; k < to; k++) {
                var += (win[k] - mean) * (win[k] - mean);
            }
            out[i] = Math.max(0.5, Math.min(12, Math.sqrt(var / (to - from))));
        }
        return out;
    }

    /** Mean of the volatility-weighted average and the harmonic mean, or NaN without moves. */
    private static double accuracy(List<MoveReview> reviews, double[] weights, int side, GamePhase phase) {
        double weighted = 0;
        double totalWeight = 0;
        double inverse = 0;
        int count = 0;
        for (MoveReview r : reviews) {
            if (r.side() == side && (phase == null || r.phase() == phase)) {
                double w = weights[r.ply()];
                weighted += r.accuracy() * w;
                totalWeight += w;
                inverse += 1 / Math.max(1, r.accuracy());
                count++;
            }
        }
        return count == 0 ? Double.NaN : (weighted / totalWeight + count / inverse) / 2;
    }

    /**
     * Rough strength estimate from the average centipawn loss (exponential fit of ACPL against
     * rating), nudged by the accuracy. Games under ten moves say too little.
     */
    static int performance(int acpl, double accuracy, int moves) {
        if (moves < 10) {
            return 0;
        }
        double byLoss = 3100 * Math.exp(-0.01 * acpl);
        double byAccuracy = 100 + 2900 * Math.pow(Math.max(0, accuracy - 35) / 65, 1.35);
        return (int) Math.round(Math.max(100, Math.min(3200, byLoss * 0.6 + byAccuracy * 0.4)) / 10) * 10;
    }
}
