package dev.ultimatechess.tools;

import dev.ultimatechess.core.bots.BotPlayer;
import dev.ultimatechess.core.bots.Champion;
import dev.ultimatechess.core.bots.Difficulty;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.engine.Evaluator;
import dev.ultimatechess.core.engine.NativeStockfish;
import dev.ultimatechess.core.engine.SearchRequest;
import dev.ultimatechess.core.engine.UciEngine;
import java.nio.file.Path;
import java.util.Random;

/**
 * Plays bot matches to estimate the strength of a difficulty level.
 *
 * <p>Usage: CalibrateBots {@code <difficulty> <opponent> <games> <seed>} where the opponent is a
 * number (Stockfish with UCI_Elo) or another difficulty.
 */
public final class CalibrateBots {
    public static void main(String[] args) throws Exception {
        Difficulty level = Difficulty.valueOf(args[0]);
        int games = Integer.parseInt(args[2]);
        Random random = new Random(Long.parseLong(args[3]));
        Path exe = NativeStockfish.extract(Path.of(System.getProperty("java.io.tmpdir"), "ucm-calibration-" + ProcessHandle.current().pid()));
        double score = 0;
        double plies = 0;
        try (UciEngine own = new UciEngine(exe, 1, 16); UciEngine other = new UciEngine(exe, 1, 16)) {
            boolean limited = Character.isDigit(args[1].charAt(0));
            if (limited) {
                other.setOption("UCI_LimitStrength", "true");
                other.setOption("UCI_Elo", args[1]);
            }
            for (int g = 0; g < games; g++) {
                Champion c = Champion.values()[(g + random.nextInt(10)) % Champion.values().length];
                BotPlayer bot = new BotPlayer(c, level, random);
                BotPlayer rival = limited ? null : new BotPlayer(Champion.values()[random.nextInt(10)], Difficulty.valueOf(args[1]), random);
                int botSide = g % 2;
                ChessGame game = new ChessGame();
                own.newGame();
                other.newGame();
                while (!game.isOver() && game.size() < 200) {
                    int move = game.sideToMove() == botSide ? bot.choose(game, -1, own).move()
                            : limited ? other.search(SearchRequest.of(game, 0, 60, 1), null).bestMove()
                            : rival.choose(game, -1, other).move();
                    game.play(move);
                }
                double s;
                if (game.isOver()) {
                    s = game.result().scoreFor(botSide);
                } else {
                    int e = Evaluator.trace(game.position()).total() * (botSide == Position.WHITE ? 1 : -1);
                    s = e > 250 ? 1 : e < -250 ? 0 : 0.5;
                }
                score += s;
                plies += game.size();
            }
        }
        double p = Math.max(0.01, Math.min(0.99, score / games));
        System.out.printf("%s vs %s: %.1f / %d  -> %+.0f Elo, %.0f plies%n", level, args[1], score, games, -400 * Math.log10(1 / p - 1), plies / games);
    }
}
