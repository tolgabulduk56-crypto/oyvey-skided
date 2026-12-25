package dev.ultimatechess.client.game;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.library.GameRecord;

/** Two people at the same computer. */
public final class LocalSession extends GameSession {
    public LocalSession(String white, String black, TimeControl control, String fen) {
        super(fen == null ? new ChessGame() : new ChessGame(fen), control);
        names[0] = white;
        names[1] = black;
    }

    @Override
    public int playerSide() {
        return -1;
    }

    @Override
    public GameRecord.Source source() {
        return GameRecord.Source.LOCAL;
    }

    @Override
    public boolean allowsHelp() {
        return true;
    }

    @Override
    public boolean controls(int side) {
        return !isOver() && !isClosed() && game.sideToMove() == side;
    }

    @Override
    public boolean play(int move) {
        return controls(game.sideToMove()) && apply(move);
    }

    @Override
    public void offerDraw() {
        clock.stop(now());
        game.finish(GameResult.DRAW, EndReason.AGREEMENT);
    }

    @Override
    public boolean canTakeBack() {
        return !isOver() && game.size() > 0;
    }

    @Override
    public void takeBack() {
        if (canTakeBack()) {
            game.takeBack(1);
            if (!clock.isUnlimited() && game.size() > 0) {
                clock.start(game.sideToMove(), now());
            } else {
                clock.stop(now());
            }
        }
    }

    @Override
    public void rematch() {
        Chess.sessions().replace(this, new LocalSession(names[1], names[0], control, game.isStandardStart() ? null : game.startFen()));
    }
}
