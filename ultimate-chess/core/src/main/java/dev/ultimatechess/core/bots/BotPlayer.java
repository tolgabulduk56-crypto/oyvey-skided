package dev.ultimatechess.core.bots;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.engine.ChessEngine;
import dev.ultimatechess.core.engine.Score;
import dev.ultimatechess.core.engine.SearchRequest;
import dev.ultimatechess.core.engine.SearchResult;
import java.util.List;
import java.util.Random;

/**
 * Chooses moves for an AI opponent. The engine supplies several candidate moves; the champion's
 * {@link StyleProfile} decides between moves of similar strength, and the difficulty adds the
 * misjudgements of a weaker player.
 */
public final class BotPlayer {
    /**
     * A chosen move.
     *
     * @param score engine score of that move for the bot, or null for repertoire moves
     */
    public record Choice(int move, Score score, boolean fromRepertoire) {
    }

    private final Champion champion;
    private final Difficulty difficulty;
    private final Random random;

    public BotPlayer(Champion champion, Difficulty difficulty, Random random) {
        this.champion = champion;
        this.difficulty = difficulty;
        this.random = random;
    }

    public Champion champion() {
        return champion;
    }

    public Difficulty difficulty() {
        return difficulty;
    }

    /**
     * Picks a move; must run on an engine worker thread.
     *
     * @param remainingMillis the bot's clock, or a negative number in untimed games
     */
    public Choice choose(ChessGame game, long remainingMillis, ChessEngine engine) {
        Position p = game.position();
        if (game.isStandardStart() && game.size() < difficulty.bookPlies) {
            int book = Repertoire.of(champion).pick(p, random);
            if (book != Move.NONE && p.isLegal(book)) {
                return new Choice(book, null, true);
            }
        }
        long budget = difficulty.timeMillis;
        if (remainingMillis >= 0) {
            budget = Math.max(30, Math.min(budget, remainingMillis / 30));
        }
        int legal = p.legalMoves().length;
        SearchResult result = engine.search(SearchRequest.of(game, difficulty.depth, budget, Math.min(difficulty.candidates, legal)), null);
        return pick(p, result);
    }

    private Choice pick(Position p, SearchResult result) {
        List<SearchResult.Line> lines = result.lines();
        SearchResult.Line top = lines.get(0);
        if (lines.size() == 1 || top.score().isWinningMate() && (top.score().mateIn() == 1 && random.nextDouble() > difficulty.oversight
                || difficulty.noise < 15)) {
            return new Choice(top.firstMove(), top.score(), false);
        }
        SearchResult.Line best = top;
        double bestValue = Double.NEGATIVE_INFINITY;
        for (SearchResult.Line line : lines) {
            double value = squash(line.score().value());
            if (difficulty.oversight > 0 && random.nextDouble() < difficulty.oversight) {
                value += 250 * random.nextDouble(); // the danger behind this move goes unnoticed
            }
            value += random.nextGaussian() * difficulty.noise;
            // A move that loses real strength is not a matter of taste.
            if (top.score().value() - line.score().value() <= 90 || difficulty.noise > 20) {
                value += difficulty.style * champion.style().score(StyleFeatures.of(p, line.moves()));
            }
            if (value > bestValue) {
                bestValue = value;
                best = line;
            }
        }
        return new Choice(best.firstMove(), best.score(), false);
    }

    /** Compresses large advantages: at +9 nobody cares about another half pawn. */
    private static double squash(int cp) {
        return cp >= 0 ? 400 * Math.log1p(cp / 400.0) : -400 * Math.log1p(-cp / 400.0);
    }

    /** Whether the bot agrees to a draw, given its own latest evaluation. */
    public boolean acceptsDraw(ChessGame game, Score own) {
        if (own == null || game.size() < 40) {
            return false;
        }
        int eagerness = champion == Champion.TAL || champion == Champion.CARLSEN || champion == Champion.FISCHER ? -60 : -15;
        return own.value() <= eagerness || own.value() <= 10 && game.size() >= 120;
    }

    /** Pause before the move appears, so that the bot feels like an opponent instead of a calculator. */
    public long thinkingMillis(ChessGame game, long remainingMillis, boolean fromRepertoire) {
        boolean recapture = game.lastMove() != Move.NONE && game.size() > 1;
        long base = fromRepertoire ? 450 + random.nextInt(700) : 800 + random.nextInt(recapture ? 1700 : 1000);
        return remainingMillis < 0 ? base : Math.max(60, Math.min(base, remainingMillis / 40));
    }
}
