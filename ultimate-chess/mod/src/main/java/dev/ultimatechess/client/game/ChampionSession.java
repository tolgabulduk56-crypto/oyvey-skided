package dev.ultimatechess.client.game;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.core.bots.BotPlayer;
import dev.ultimatechess.core.bots.Champion;
import dev.ultimatechess.core.bots.Difficulty;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.engine.EngineService;
import dev.ultimatechess.core.engine.Score;
import dev.ultimatechess.core.library.GameRecord;
import java.util.Random;

/** The player against an AI champion. */
public final class ChampionSession extends GameSession {
    private final BotPlayer bot;
    private final int side;
    private EngineService.Job<BotPlayer.Choice> thinking;
    private long thinkingSince;
    private long playAt;
    private BotPlayer.Choice choice;
    private Score lastScore;
    private String notice;
    private long noticeUntil;
    private String problem;

    public ChampionSession(Champion champion, Difficulty difficulty, int playerSide, TimeControl control, String fen) {
        super(fen == null ? new ChessGame() : new ChessGame(fen), control);
        bot = new BotPlayer(champion, difficulty, new Random());
        side = playerSide;
        names[side] = Chess.playerName();
        names[side ^ 1] = champion.botName();
        ratings[side ^ 1] = difficulty.rating();
    }

    public Champion champion() {
        return bot.champion();
    }

    public Difficulty difficulty() {
        return bot.difficulty();
    }

    @Override
    public int playerSide() {
        return side;
    }

    @Override
    public GameRecord.Source source() {
        return GameRecord.Source.AI;
    }

    @Override
    public boolean allowsHelp() {
        return true;
    }

    @Override
    public boolean controls(int s) {
        return s == side && !isOver() && !isClosed() && game.sideToMove() == side;
    }

    @Override
    public boolean play(int move) {
        return controls(game.sideToMove()) && apply(move);
    }

    @Override
    public void tick() {
        super.tick();
        if (isOver() || isClosed()) {
            stopThinking();
            return;
        }
        if (game.sideToMove() == side) {
            return;
        }
        long now = now();
        if (choice != null) {
            if (now >= playAt) {
                lastScore = choice.score() != null ? choice.score() : lastScore;
                int move = choice.move();
                choice = null;
                apply(move);
            }
        } else if (thinking == null) {
            ChessGame snapshot = copy(game);
            long remaining = clock.isUnlimited() ? -1 : clock.remaining(side ^ 1, now);
            thinkingSince = now;
            thinking = Chess.engine().submit(engine -> bot.choose(snapshot, remaining, engine));
        } else if (thinking.future().isDone()) {
            EngineService.Job<BotPlayer.Choice> job = thinking;
            thinking = null;
            try {
                choice = job.future().join();
                long remaining = clock.isUnlimited() ? -1 : clock.remaining(side ^ 1, now);
                playAt = thinkingSince + bot.thinkingMillis(game, remaining, choice.fromRepertoire());
            } catch (RuntimeException e) {
                problem = "The engine failed. " + (Chess.engine().lastProblem() == null ? "" : Chess.engine().lastProblem());
                // Without an engine the game cannot continue; a random legal move keeps it alive.
                int[] legal = game.position().legalMoves();
                choice = new BotPlayer.Choice(legal[new Random().nextInt(legal.length)], null, false);
                playAt = now;
            }
        }
    }

    static ChessGame copy(ChessGame g) {
        ChessGame c = new ChessGame(g.startFen());
        for (int m : g.moves()) {
            c.play(m);
        }
        return c;
    }

    private void stopThinking() {
        if (thinking != null) {
            thinking.cancel();
            thinking = null;
        }
        choice = null;
    }

    public boolean isThinking() {
        return !isOver() && game.sideToMove() != side;
    }

    @Override
    public void offerDraw() {
        if (bot.acceptsDraw(game, lastScore)) {
            stopThinking();
            clock.stop(now());
            game.finish(GameResult.DRAW, EndReason.AGREEMENT);
        } else {
            notice = champion().botName() + " declines the draw.";
            noticeUntil = System.currentTimeMillis() + 4000;
        }
    }

    @Override
    public String notice() {
        return problem != null ? problem : System.currentTimeMillis() < noticeUntil ? notice : null;
    }

    @Override
    public boolean canTakeBack() {
        return !isOver() && game.size() > (side == Position.WHITE ? 0 : 1);
    }

    @Override
    public void takeBack() {
        if (canTakeBack()) {
            stopThinking();
            game.takeBack(game.sideToMove() == side ? 2 : 1);
            if (!clock.isUnlimited() && game.size() > 0) {
                clock.start(side, now());
            } else {
                clock.stop(now());
            }
        }
    }

    @Override
    public void rematch() {
        Chess.sessions().replace(this, new ChampionSession(champion(), difficulty(), side ^ 1, control, game.isStandardStart() ? null : game.startFen()));
    }

    @Override
    public void close() {
        super.close();
        stopThinking();
    }

    @Override
    public String status() {
        return !isOver() && game.sideToMove() != side ? champion().botName() + " is thinking…" : super.status();
    }
}
