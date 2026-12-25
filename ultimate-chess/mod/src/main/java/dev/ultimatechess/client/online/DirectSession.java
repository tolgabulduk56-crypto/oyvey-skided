package dev.ultimatechess.client.online;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.GameSession;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.San;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.direct.DirectMessage;
import dev.ultimatechess.core.library.GameRecord;

/**
 * A friendly game with a player of the same Minecraft server, carried by private chat messages. Both
 * sides check every move themselves; each side is responsible for its own clock.
 */
public final class DirectSession extends GameSession {
    /** The opponent's last message may still be under way when their clock reaches zero here. */
    private static final long GRACE_MILLIS = 12_000;
    private static final long ABSENCE_MILLIS = 120_000;

    private final DirectLink link;
    private final String id;
    private final int side;
    private int drawOffer = -1;
    private int rematchOffer = -1;
    private long absentSince;
    private long flaggedSince;
    private long lastSync;
    private String notice;
    private long noticeUntil;

    DirectSession(DirectLink link, String id, String me, String opponent, int side, TimeControl control) {
        super(new ChessGame(), control);
        this.link = link;
        this.id = id;
        this.side = side;
        names[side] = me;
        names[side ^ 1] = opponent;
    }

    public String id() {
        return id;
    }

    public String opponent() {
        return names[side ^ 1];
    }

    @Override
    public int playerSide() {
        return side;
    }

    @Override
    public GameRecord.Source source() {
        return GameRecord.Source.DIRECT;
    }

    @Override
    protected long now() {
        return System.nanoTime() / 1_000_000;
    }

    @Override
    protected boolean runsOwnClock() {
        return false;
    }

    @Override
    public boolean controls(int s) {
        return s == side && !isOver() && !isClosed() && game.sideToMove() == side;
    }

    @Override
    public boolean play(int move) {
        int ply = game.size();
        String san = game.position().isLegal(move) ? San.format(game.position(), move) : null;
        if (!controls(game.sideToMove()) || !apply(move)) {
            return false;
        }
        drawOffer = -1;
        send(ply, move, san);
        return true;
    }

    private void send(int ply, int move, String san) {
        long left = clock.isUnlimited() ? -1 : Math.max(0, game.plies().get(ply).clockMillis());
        link.send(opponent(), new DirectMessage.Move(id, ply, Move.uci(move), left, san));
    }

    void receive(DirectMessage message) {
        absentSince = 0;
        if (isOver() && !(message instanceof DirectMessage.Rematch) && !(message instanceof DirectMessage.Sync)) {
            return;
        }
        switch (message) {
            case DirectMessage.Move m -> moved(m);
            case DirectMessage.Sync m -> {
                if (m.size() < game.size() && m.size() % 2 == side) {
                    ChessGame.Ply p = game.plies().get(m.size());
                    send(m.size(), p.move(), p.san());
                }
            }
            case DirectMessage.Flag m -> {
                clock.stop(now());
                game.flag(side ^ 1);
            }
            case DirectMessage.Resign m -> {
                clock.stop(now());
                if (game.size() < 2) {
                    game.finish(GameResult.ABORTED, EndReason.ABORTED);
                } else {
                    game.resign(side ^ 1);
                }
            }
            case DirectMessage.Draw m -> {
                if (drawOffer == side) {
                    clock.stop(now());
                    game.finish(GameResult.DRAW, EndReason.AGREEMENT);
                } else {
                    drawOffer = side ^ 1;
                    Online.notify(this, "handshake", "Draw offer", opponent() + " offers a draw.", this::hasDrawOffer);
                }
            }
            case DirectMessage.NoDraw m -> {
                drawOffer = -1;
                say(opponent() + " declines the draw.");
            }
            case DirectMessage.Rematch m -> {
                boolean both = rematchOffer == side;
                rematchOffer = side ^ 1;
                if (both) {
                    link.rematch(this);
                } else {
                    Online.notify(this, "repeat", "Rematch?", opponent() + " would like to play again.", this::hasRematchOffer);
                }
            }
            default -> {
            }
        }
    }

    private void moved(DirectMessage.Move m) {
        if (m.ply() < game.size() || m.ply() % 2 == side) {
            return;
        }
        long before = clock.isUnlimited() ? -1 : clock.remaining(side ^ 1, now());
        if (m.ply() > game.size() || !apply(game.position().parseUci(m.uci()))) {
            requestSync();
            return;
        }
        flaggedSince = 0;
        drawOffer = -1;
        if (!clock.isUnlimited() && m.clock() >= 0) {
            // The opponent knows best how long the move took, but time can never be gained this way.
            long limit = Math.max(before, 0) + control.incrementSeconds() * 1000L + GRACE_MILLIS;
            long left = Math.min(m.clock(), limit);
            clock.setRemaining(side ^ 1, left, now());
            game.setClock(game.size() - 1, left);
        }
    }

    private void requestSync() {
        long now = System.currentTimeMillis();
        if (now - lastSync > 5000) {
            lastSync = now;
            link.send(opponent(), new DirectMessage.Sync(id, game.size()));
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (isOver()) {
            return;
        }
        long now = now();
        if (clock.flagged(now)) {
            if (clock.running() == side) {
                clock.stop(now);
                game.flag(side);
                link.send(opponent(), new DirectMessage.Flag(id));
                return;
            }
            if (flaggedSince == 0) {
                flaggedSince = now;
                requestSync();
            } else if (now - flaggedSince > GRACE_MILLIS) {
                clock.stop(now);
                game.flag(side ^ 1);
                return;
            }
        }
        if (link.isPresent(opponent())) {
            absentSince = 0;
        } else if (absentSince == 0) {
            absentSince = now;
        } else if (now - absentSince > ABSENCE_MILLIS) {
            clock.stop(now);
            if (game.size() < 2) {
                game.finish(GameResult.ABORTED, EndReason.ABORTED);
            } else {
                // Without a Minecraft connection it was this player who left.
                game.finish(link.isAvailable() ? win(side) : win(side ^ 1), EndReason.ABANDONED);
            }
        }
    }

    private static GameResult win(int s) {
        return s == 0 ? GameResult.WHITE_WINS : GameResult.BLACK_WINS;
    }

    void say(String text) {
        notice = text;
        noticeUntil = System.currentTimeMillis() + 6000;
    }

    @Override
    public void resign() {
        if (isOver()) {
            return;
        }
        link.send(opponent(), new DirectMessage.Resign(id));
        if (game.size() < 2) {
            clock.stop(now());
            game.finish(GameResult.ABORTED, EndReason.ABORTED);
        } else {
            super.resign();
        }
    }

    @Override
    public boolean canOfferDraw() {
        return super.canOfferDraw() && drawOffer < 0;
    }

    @Override
    public void offerDraw() {
        link.send(opponent(), new DirectMessage.Draw(id));
        if (drawOffer == (side ^ 1)) {
            clock.stop(now());
            game.finish(GameResult.DRAW, EndReason.AGREEMENT);
        } else {
            drawOffer = side;
            say("You offered a draw.");
        }
    }

    @Override
    public boolean hasDrawOffer() {
        return !isOver() && drawOffer == (side ^ 1);
    }

    @Override
    public void declineDraw() {
        drawOffer = -1;
        link.send(opponent(), new DirectMessage.NoDraw(id));
    }

    @Override
    public boolean canRematch() {
        return isOver() && rematchOffer != side && link.isPresent(opponent());
    }

    public boolean hasRematchOffer() {
        return isOver() && rematchOffer == (side ^ 1);
    }

    @Override
    public void rematch() {
        link.send(opponent(), new DirectMessage.Rematch(id));
        boolean both = rematchOffer == (side ^ 1);
        rematchOffer = side;
        if (both) {
            link.rematch(this);
        }
    }

    @Override
    public String detail(int s) {
        return s == side ? "" : "Direct Link";
    }

    @Override
    public String notice() {
        if (link.problem() != null && !isOver()) {
            return link.problem();
        }
        if (!isOver() && absentSince != 0) {
            return (link.isAvailable() ? opponent() + " has left the server" : "You left the server") + " (" + Math.max(0, (ABSENCE_MILLIS - now() + absentSince) / 1000) + " s to come back).";
        }
        if (hasRematchOffer()) {
            return opponent() + " would like a rematch!";
        }
        if (isOver() && rematchOffer == side) {
            return "Rematch offered. Waiting for " + opponent() + "…";
        }
        return System.currentTimeMillis() < noticeUntil ? notice : null;
    }

    @Override
    public void close() {
        if (!isClosed()) {
            Chess.boards().removeDirect(id);
        }
        super.close();
    }
}
