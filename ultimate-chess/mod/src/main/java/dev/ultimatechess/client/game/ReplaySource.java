package dev.ultimatechess.client.game;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.library.GameRecord;

/** A stored game that is shown move by move, by hand or automatically. */
public final class ReplaySource implements BoardSource {
    private final GameRecord record;
    private final ChessGame game;
    private int ply;
    private Position position;
    private boolean playing;
    private boolean loop;
    private int wait;

    public ReplaySource(GameRecord record, boolean loop) {
        this.record = record;
        this.game = record.toGame();
        this.loop = loop;
        this.playing = loop;
        show(loop ? 0 : game.size());
    }

    public GameRecord record() {
        return record;
    }

    @Override
    public ChessGame game() {
        return game;
    }

    @Override
    public int shownPly() {
        return ply;
    }

    @Override
    public Position position() {
        return position;
    }

    public void show(int p) {
        ply = Math.max(0, Math.min(game.size(), p));
        position = game.positionAt(ply);
        wait = 0;
    }

    public boolean isPlaying() {
        return playing;
    }

    public void setPlaying(boolean p) {
        playing = p;
        wait = 0;
        if (p && ply == game.size()) {
            show(0);
        }
    }

    @Override
    public void tick() {
        if (!playing || ++wait < (ply == game.size() ? 160 : 28)) {
            return;
        }
        if (ply < game.size()) {
            show(ply + 1);
        } else if (loop) {
            show(0);
        } else {
            playing = false;
        }
    }

    @Override
    public String name(int side) {
        return record.name(side);
    }

    @Override
    public String detail(int side) {
        return record.rating(side) > 0 ? String.valueOf(record.rating(side)) : "";
    }

    @Override
    public long clock(int side) {
        // The time a player had left after the latest own move, when the game was recorded with clocks.
        for (int i = ply - 1; i >= 0; i--) {
            boolean white = game.positionAt(i).sideToMove() == Position.WHITE;
            if (white == (side == Position.WHITE)) {
                return game.plies().get(i).clockMillis();
            }
        }
        return -1;
    }

    @Override
    public String status() {
        return ply == game.size() ? game.outcomeText() : "Move " + (ply / 2 + (ply % 2)) + " of " + (game.size() + 1) / 2;
    }
}
