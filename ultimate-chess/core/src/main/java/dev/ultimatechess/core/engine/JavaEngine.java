package dev.ultimatechess.core.engine;

import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * The built-in engine: a compact alpha-beta searcher written in plain Java. It is the fallback when
 * the native Stockfish process cannot be started, so the mod always has a working engine.
 */
public final class JavaEngine implements ChessEngine {
    private static final int INFINITY = 32_000;
    private static final int MATE = 31_000;
    private static final int MATE_BOUND = MATE - 512;
    private static final int MAX_PLY = 96;
    private static final int TT_BITS = 19;
    private static final int TT_MASK = (1 << TT_BITS) - 1;
    private static final int EXACT = 0;
    private static final int LOWER = 1;
    private static final int UPPER = 2;

    private final long[] ttKeys = new long[1 << TT_BITS];
    private final long[] ttData = new long[1 << TT_BITS];
    private final int[][] killers = new int[MAX_PLY + 1][2];
    private final int[][][] history = new int[2][64][64];
    private final int[][] moveBuffers = new int[MAX_PLY + 1][Position.MAX_MOVES];
    private final int[][] scoreBuffers = new int[MAX_PLY + 1][Position.MAX_MOVES];
    private final int[][] pv = new int[MAX_PLY + 2][MAX_PLY + 2];
    private final int[] pvLength = new int[MAX_PLY + 2];

    private volatile boolean stopRequested;
    private boolean aborted;
    private long deadline;
    private long nodeLimit;
    private long nodes;
    private Position pos;

    @Override
    public String name() {
        return "Built-in engine";
    }

    @Override
    public void stop() {
        stopRequested = true;
    }

    @Override
    public synchronized void newGame() {
        java.util.Arrays.fill(ttKeys, 0);
        java.util.Arrays.fill(ttData, 0);
        for (int[][] side : history) {
            for (int[] row : side) {
                java.util.Arrays.fill(row, 0);
            }
        }
    }

    @Override
    public boolean isUsable() {
        return true;
    }

    @Override
    public void close() {
        stop();
    }

    @Override
    public synchronized SearchResult search(SearchRequest request, Consumer<SearchResult> progress) {
        stopRequested = false;
        aborted = false;
        nodes = 0;
        pos = request.position();
        nodeLimit = request.nodes() > 0 ? request.nodes() : Long.MAX_VALUE;
        deadline = request.timeMillis() > 0 ? System.nanoTime() + request.timeMillis() * 1_000_000L : Long.MAX_VALUE;
        for (int[] k : killers) {
            k[0] = k[1] = Move.NONE;
        }
        int[] root = pos.legalMoves();
        if (root.length == 0) {
            return new SearchResult(List.of(), 0, 0);
        }
        int maxDepth = request.depth() > 0 ? Math.min(request.depth(), MAX_PLY - 24) : MAX_PLY - 24;
        int lines = Math.min(request.multiPv(), root.length);
        SearchResult best = new SearchResult(List.of(new SearchResult.Line(Score.EQUAL, List.of(root[0]), 0)), 0, 0);
        List<SearchResult.Line> previous = new ArrayList<>();
        for (int depth = 1; depth <= maxDepth; depth++) {
            List<SearchResult.Line> found = new ArrayList<>();
            List<Integer> excluded = new ArrayList<>();
            for (int i = 0; i < lines; i++) {
                int guess = i < previous.size() ? previous.get(i).score().value() : 0;
                int value = searchRoot(root, excluded, depth, guess, i < previous.size() ? previous.get(i).firstMove() : Move.NONE);
                if (aborted) {
                    break;
                }
                List<Integer> moves = new ArrayList<>();
                for (int k = 0; k < pvLength[0]; k++) {
                    moves.add(pv[0][k]);
                }
                found.add(new SearchResult.Line(toScore(value), Collections.unmodifiableList(moves), depth));
                excluded.add(moves.get(0));
            }
            if (aborted) {
                break;
            }
            found.sort((a, b) -> b.score().value() - a.score().value());
            previous = found;
            best = new SearchResult(Collections.unmodifiableList(found), depth, nodes);
            if (progress != null) {
                progress.accept(best);
            }
            if (root.length == 1 && request.timeMillis() > 0 && depth >= 6) {
                break;
            }
            Score top = found.get(0).score();
            if (top.mate() && top.mateIn() * 2 < depth && lines == 1) {
                break;
            }
        }
        return best;
    }

    private static Score toScore(int value) {
        if (value > MATE_BOUND) {
            return Score.mate((MATE - value + 1) / 2);
        }
        if (value < -MATE_BOUND) {
            return Score.mate(-((MATE + value + 1) / 2));
        }
        return Score.cp(value);
    }

    private int searchRoot(int[] root, List<Integer> excluded, int depth, int guess, int first) {
        int window = depth >= 5 && Math.abs(guess) < 5000 ? 35 : INFINITY;
        int alpha = Math.max(-INFINITY, guess - window);
        int beta = Math.min(INFINITY, guess + window);
        while (true) {
            int value = rootAlphaBeta(root, excluded, depth, alpha, beta, first);
            if (aborted) {
                return value;
            }
            if (value <= alpha && alpha > -INFINITY) {
                alpha = -INFINITY;
            } else if (value >= beta && beta < INFINITY) {
                beta = INFINITY;
            } else {
                return value;
            }
        }
    }

    private int rootAlphaBeta(int[] root, List<Integer> excluded, int depth, int alpha, int beta, int first) {
        int n = 0;
        int[] moves = moveBuffers[0];
        for (int m : root) {
            if (!excluded.contains(m)) {
                moves[n++] = m;
            }
        }
        int[] scores = scoreBuffers[0];
        scoreMoves(moves, scores, n, first != Move.NONE ? first : ttMove(pos.key()), 0);
        int best = -INFINITY;
        pvLength[0] = 0;
        for (int i = 0; i < n; i++) {
            int move = pick(moves, scores, i, n);
            pos.make(move);
            int value;
            if (i == 0) {
                value = -alphaBeta(depth - 1, -beta, -alpha, 1, true);
            } else {
                value = -alphaBeta(depth - 1, -alpha - 1, -alpha, 1, true);
                if (value > alpha && value < beta) {
                    value = -alphaBeta(depth - 1, -beta, -alpha, 1, true);
                }
            }
            pos.unmake();
            if (aborted) {
                return best;
            }
            if (value > best) {
                best = value;
                if (value > alpha || i == 0) {
                    updatePv(0, move);
                }
                alpha = Math.max(alpha, value);
                if (alpha >= beta) {
                    break;
                }
            }
        }
        return best;
    }

    private void updatePv(int ply, int move) {
        pv[ply][0] = move;
        int len = pvLength[ply + 1];
        System.arraycopy(pv[ply + 1], 0, pv[ply], 1, len);
        pvLength[ply] = len + 1;
    }

    private boolean shouldAbort() {
        if ((nodes & 1023) == 0 && (stopRequested || System.nanoTime() > deadline || Thread.currentThread().isInterrupted())
                || nodes > nodeLimit) {
            aborted = true;
        }
        return aborted;
    }

    private int ttMove(long key) {
        int slot = (int) key & TT_MASK;
        return ttKeys[slot] == key ? (int) (ttData[slot] & 0x7FFF) : Move.NONE;
    }

    private int alphaBeta(int depth, int alpha, int beta, int ply, boolean allowNull) {
        pvLength[ply] = 0;
        nodes++;
        if (shouldAbort()) {
            return 0;
        }
        if (pos.halfmoveClock() >= 100 || pos.repetitions() >= 2 || pos.isInsufficientMaterial()) {
            return 0;
        }
        if (ply >= MAX_PLY - 1) {
            return Evaluator.evaluate(pos);
        }
        // Mate distance pruning
        alpha = Math.max(alpha, -MATE + ply);
        beta = Math.min(beta, MATE - ply - 1);
        if (alpha >= beta) {
            return alpha;
        }
        boolean inCheck = pos.inCheck();
        if (inCheck) {
            depth++;
        }
        if (depth <= 0) {
            return quiesce(alpha, beta, ply);
        }
        boolean pvNode = beta - alpha > 1;
        long key = pos.key();
        int slot = (int) key & TT_MASK;
        int hashMove = Move.NONE;
        if (ttKeys[slot] == key) {
            long data = ttData[slot];
            hashMove = (int) (data & 0x7FFF);
            int ttDepth = (int) (data >>> 16 & 0xFF);
            int bound = (int) (data >>> 24 & 3);
            int value = fromTt((short) (data >>> 32), ply);
            if (!pvNode && ttDepth >= depth && (bound == EXACT || bound == LOWER && value >= beta || bound == UPPER && value <= alpha)) {
                return value;
            }
        }
        int staticEval = inCheck ? -INFINITY : Evaluator.evaluate(pos);
        if (!pvNode && !inCheck && Math.abs(beta) < MATE_BOUND) {
            if (depth <= 6 && staticEval - 85 * depth >= beta) {
                return staticEval;
            }
            boolean pieces = (pos.pieces(pos.sideToMove()) & ~pos.piecesOfType(Position.PAWN) & ~pos.piecesOfType(Position.KING)) != 0;
            if (allowNull && depth >= 3 && staticEval >= beta && pieces) {
                int r = 3 + depth / 5 + Math.min(2, (staticEval - beta) / 200);
                pos.makeNull();
                int value = -alphaBeta(depth - 1 - r, -beta, -beta + 1, ply + 1, false);
                pos.unmake();
                if (aborted) {
                    return 0;
                }
                if (value >= beta) {
                    return value > MATE_BOUND ? beta : value;
                }
            }
        }
        if (hashMove == Move.NONE && depth >= 6) {
            depth--; // internal iterative reduction
        }
        int[] moves = moveBuffers[ply];
        int[] scores = scoreBuffers[ply];
        int n = pos.generate(moves, false);
        if (n == 0) {
            return inCheck ? -MATE + ply : 0;
        }
        scoreMoves(moves, scores, n, hashMove, ply);
        int best = -INFINITY;
        int bestMove = Move.NONE;
        int originalAlpha = alpha;
        int us = pos.sideToMove();
        for (int i = 0; i < n; i++) {
            int move = pick(moves, scores, i, n);
            boolean quiet = !pos.isCapture(move) && Move.promotion(move) == 0;
            if (!pvNode && !inCheck && best > -MATE_BOUND) {
                if (quiet && depth <= 4 && i > 4 + depth * depth * 2) {
                    continue;
                }
                if (quiet && depth <= 5 && staticEval + 110 * depth + 60 < alpha) {
                    continue;
                }
                if (!quiet && depth <= 4 && scores[i] < 0 && See.evaluate(pos, move) < -90 * depth) {
                    continue;
                }
            }
            pos.make(move);
            int value;
            if (i == 0) {
                value = -alphaBeta(depth - 1, -beta, -alpha, ply + 1, true);
            } else {
                int reduction = 0;
                if (depth >= 3 && i >= 3 && quiet && !inCheck) {
                    reduction = (int) (0.6 + Math.log(depth) * Math.log(i) / 2.1);
                    if (pvNode) {
                        reduction--;
                    }
                    if (pos.inCheck()) {
                        reduction--;
                    }
                    reduction = Math.max(0, Math.min(depth - 2, reduction));
                }
                value = -alphaBeta(depth - 1 - reduction, -alpha - 1, -alpha, ply + 1, true);
                if (value > alpha && reduction > 0) {
                    value = -alphaBeta(depth - 1, -alpha - 1, -alpha, ply + 1, true);
                }
                if (value > alpha && value < beta) {
                    value = -alphaBeta(depth - 1, -beta, -alpha, ply + 1, true);
                }
            }
            pos.unmake();
            if (aborted) {
                return 0;
            }
            if (value > best) {
                best = value;
                bestMove = move;
                if (value > alpha) {
                    alpha = value;
                    if (pvNode) {
                        updatePv(ply, move);
                    }
                    if (alpha >= beta) {
                        if (quiet) {
                            if (killers[ply][0] != move) {
                                killers[ply][1] = killers[ply][0];
                                killers[ply][0] = move;
                            }
                            int[] h = history[us][Move.from(move)];
                            int to = Move.to(move);
                            h[to] = Math.min(9000, h[to] + depth * depth);
                        }
                        break;
                    }
                }
            }
        }
        if (best == -INFINITY) {
            return Math.max(originalAlpha, staticEval);
        }
        int bound = best >= beta ? LOWER : best > originalAlpha ? EXACT : UPPER;
        ttKeys[slot] = key;
        ttData[slot] = bestMove & 0x7FFFL | (long) Math.min(255, depth) << 16 | (long) bound << 24
                | (toTt(best, ply) & 0xFFFFL) << 32;
        return best;
    }

    private static int toTt(int value, int ply) {
        return value > MATE_BOUND ? value + ply : value < -MATE_BOUND ? value - ply : value;
    }

    private static int fromTt(int value, int ply) {
        return value > MATE_BOUND ? value - ply : value < -MATE_BOUND ? value + ply : value;
    }

    private int quiesce(int alpha, int beta, int ply) {
        nodes++;
        if (shouldAbort()) {
            return 0;
        }
        int stand = Evaluator.evaluate(pos);
        if (stand >= beta || ply >= MAX_PLY - 1) {
            return stand;
        }
        alpha = Math.max(alpha, stand);
        int best = stand;
        int[] moves = moveBuffers[ply];
        int[] scores = scoreBuffers[ply];
        int n = pos.generate(moves, true);
        scoreMoves(moves, scores, n, Move.NONE, ply);
        for (int i = 0; i < n; i++) {
            int move = pick(moves, scores, i, n);
            int gain = See.VALUE[pos.capturedType(move)] + (Move.promotion(move) != 0 ? 800 : 0);
            if (stand + gain + 150 < alpha || See.evaluate(pos, move) < 0) {
                continue;
            }
            pos.make(move);
            int value = -quiesce(-beta, -alpha, ply + 1);
            pos.unmake();
            if (aborted) {
                return 0;
            }
            if (value > best) {
                best = value;
                alpha = Math.max(alpha, value);
                if (alpha >= beta) {
                    break;
                }
            }
        }
        return best;
    }

    private void scoreMoves(int[] moves, int[] scores, int n, int hashMove, int ply) {
        int us = pos.sideToMove();
        for (int i = 0; i < n; i++) {
            int m = moves[i];
            if (m == hashMove) {
                scores[i] = 1_000_000;
                continue;
            }
            int victim = pos.capturedType(m);
            int promo = Move.promotion(m);
            if (victim != 0 || promo == Position.QUEEN) {
                int attacker = Position.typeOf(pos.at(Move.from(m)));
                int value = See.VALUE[victim] * 16 - See.VALUE[attacker] / 10 + (promo != 0 ? 12_000 : 0);
                boolean bad = See.VALUE[attacker] > See.VALUE[victim] && promo == 0 && See.evaluate(pos, m) < 0;
                scores[i] = bad ? value - 100_000 : 100_000 + value;
            } else if (m == killers[ply][0]) {
                scores[i] = 90_000;
            } else if (m == killers[ply][1]) {
                scores[i] = 80_000;
            } else {
                scores[i] = history[us][Move.from(m)][Move.to(m)] - (promo != 0 ? 50_000 : 0);
            }
        }
    }

    private static int pick(int[] moves, int[] scores, int i, int n) {
        int best = i;
        for (int j = i + 1; j < n; j++) {
            if (scores[j] > scores[best]) {
                best = j;
            }
        }
        int m = moves[best];
        moves[best] = moves[i];
        moves[i] = m;
        int s = scores[best];
        scores[best] = scores[i];
        scores[i] = s;
        return m;
    }
}
