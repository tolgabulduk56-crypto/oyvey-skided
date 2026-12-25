package dev.ultimatechess.core.bots;

import dev.ultimatechess.core.analysis.GameAnalyzer;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.Squares;
import dev.ultimatechess.core.engine.Evaluator;
import dev.ultimatechess.core.engine.Evaluator.Term;
import dev.ultimatechess.core.engine.See;
import java.util.List;

/** Measurable character of a candidate move, each value roughly between 0 and 1 (or -1 and 1). */
record StyleFeatures(double attack, double sacrifice, double complexity, double trades, double structure, double space,
                     double activity, double safety, double restriction, double endgame, double openness) {
    private static final int HORIZON = 5;
    private static final long CENTER_FILES = 0x3C3C3C3C3C3C3C3CL;

    static StyleFeatures of(Position before, List<Integer> line) {
        int move = line.get(0);
        int us = before.sideToMove();
        Position after = before.copy();
        after.make(move);
        Position end = before.copy();
        for (int i = 0; i < Math.min(HORIZON, line.size()); i++) {
            end.make(line.get(i));
        }
        Evaluator.Trace t = Evaluator.trace(end);
        int[] own = us == Position.WHITE ? t.white() : t.black();
        int[] their = us == Position.WHITE ? t.black() : t.white();

        int enemyKing = end.kingSquare(us ^ 1);
        int approach = Squares.distance(Move.from(move), enemyKing) - Squares.distance(Move.to(move), enemyKing);
        double attack = -their[Term.KING_SAFETY.ordinal()] / 110.0 + (after.inCheck() ? 0.15 : 0) + 0.05 * approach;
        int offered = GameAnalyzer.offeredMaterial(before, after, move);
        int balance = material(end, us) - material(end, us ^ 1) - material(before, us) + material(before, us ^ 1);
        double sacrifice = clamp(offered / 400.0, 0, 1) + clamp(-balance / 400.0, 0, 1);
        int pieces = Long.bitCount(before.occupied() & ~before.piecesOfType(Position.PAWN));
        int left = Long.bitCount(end.occupied() & ~end.piecesOfType(Position.PAWN));
        long tension = See.attackMap(end, us) & end.pieces(us ^ 1);
        long counter = See.attackMap(end, us ^ 1) & end.pieces(us);
        int phase = Evaluator.phase(end);
        return new StyleFeatures(clamp(attack, 0, 1.3), clamp(sacrifice, 0, 1),
                clamp((Long.bitCount(tension) + Long.bitCount(counter)) / 9.0 + phase / 80.0, 0, 1),
                clamp((pieces - left) / 3.0, 0, 1),
                clamp(t.advantage(Term.PAWN_STRUCTURE, us) / 60.0, -1, 1),
                clamp(t.advantage(Term.SPACE, us) / 40.0, -1, 1),
                clamp(t.advantage(Term.MOBILITY, us) / 80.0, -1, 1),
                clamp(own[Term.KING_SAFETY.ordinal()] / 90.0, -1, 0.5),
                clamp(-their[Term.MOBILITY.ordinal()] / 70.0, -1, 1),
                1 - phase / 24.0,
                (8 - Long.bitCount(end.piecesOfType(Position.PAWN) & CENTER_FILES)) / 8.0);
    }

    private static int material(Position p, int color) {
        int sum = 0;
        for (int type = Position.PAWN; type <= Position.QUEEN; type++) {
            sum += See.VALUE[type] * p.count(color, type);
        }
        return sum;
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
