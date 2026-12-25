package dev.ultimatechess.client.online;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.GameSession;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.library.GameRecord;
import dev.ultimatechess.core.protocol.ClientMessage;
import dev.ultimatechess.core.protocol.Reactions;
import dev.ultimatechess.core.protocol.ServerMessage;
import java.util.Locale;

/** A game that runs on a chess server, as a player or as a spectator. The server decides everything. */
public final class OnlineSession extends GameSession {
    private final Online online;
    private final String id;
    private final int side;
    private final boolean ranked;
    private final String board;
    private int drawOffer = -1;
    private int rematchOffer = -1;
    private int spectators;
    private final long[] absentUntil = new long[2];
    private int[] before;
    private int[] after;
    private String notice;
    private long noticeUntil;
    /** Set while the server has not confirmed the last own move yet. */
    private int unconfirmed = -1;
    /** The server has announced the end, together with new ratings. */
    private boolean finished;

    OnlineSession(Online online, ServerMessage.GameInfo info, int side) {
        super(new ChessGame(), new TimeControl(info.base(), info.increment()));
        this.online = online;
        this.id = info.id();
        this.side = side;
        this.ranked = info.ranked();
        this.board = info.board();
        names[0] = info.white();
        names[1] = info.black();
        ratings[0] = info.whiteRating();
        ratings[1] = info.blackRating();
        sync(info);
    }

    // -------------------------------------------------------------- server

    /** Takes over the complete state sent by the server. */
    void sync(ServerMessage.GameInfo info) {
        ChessGame g = new ChessGame();
        if (info.moves() != null && !info.moves().isBlank()) {
            for (String uci : info.moves().trim().split(" ")) {
                if (!g.play(g.position().parseUci(uci), -1)) {
                    break;
                }
            }
        }
        // Clock times of earlier moves are only known here.
        for (int i = 0; i < Math.min(g.size(), game.size()) && game.plies().get(i).move() == g.plies().get(i).move(); i++) {
            g.setClock(i, game.plies().get(i).clockMillis());
        }
        game = g;
        unconfirmed = -1;
        spectators = info.spectators();
        clocks(info.clocks(), info.running());
        if (info.result() != GameResult.ONGOING) {
            g.settle(info.result(), info.reason());
            finished = true;
        }
    }

    private void clocks(long[] left, int running) {
        if (left == null || left.length != 2 || clock.isUnlimited()) {
            return;
        }
        long now = now();
        clock.stop(now);
        clock.setRemaining(0, left[0], now);
        clock.setRemaining(1, left[1], now);
        if (running >= 0) {
            clock.start(running, now);
        }
    }

    /** @return false when the move does not fit, so that the complete state has to be requested */
    boolean moved(ServerMessage.Moved m) {
        drawOffer = -1;
        if (m.ply() == game.size() && game.lastMove() != Move.NONE && Move.uci(game.lastMove()).equals(m.uci())) {
            unconfirmed = -1;
        } else {
            if (m.ply() != game.size() + 1 || !game.play(game.position().parseUci(m.uci()), -1)) {
                return false;
            }
        }
        // The clocks start once both sides have moved.
        clocks(m.clocks(), game.isOver() || game.size() < 2 ? -1 : game.sideToMove());
        if (!clock.isUnlimited() && m.clocks() != null) {
            game.setClock(game.size() - 1, m.clocks()[game.sideToMove() ^ 1]);
        }
        return true;
    }

    void ended(ServerMessage.Ended m) {
        clocks(m.clocks(), -1);
        game.settle(m.result(), m.reason());
        finished = true;
        before = m.before();
        after = m.after();
        drawOffer = -1;
        absentUntil[0] = absentUntil[1] = 0;
    }

    void drawOffered(int by) {
        drawOffer = by;
        if (by == side) {
            say("You offered a draw.");
        }
    }

    void drawDeclined() {
        if (drawOffer == side) {
            say(names[side ^ 1] + " declines the draw.");
        }
        drawOffer = -1;
    }

    void rematchOffered(int by) {
        rematchOffer = by;
    }

    void presence(ServerMessage.Presence p) {
        if (p.side() != side) {
            absentUntil[p.side()] = p.connected() ? 0 : System.currentTimeMillis() + p.secondsLeft() * 1000L;
            if (p.connected() && !isOver()) {
                say(names[p.side()] + " is back.");
            }
        }
    }

    void reacted(int by, int phrase) {
        say(names[by] + ": " + Reactions.phrase(phrase));
    }

    void say(String text) {
        notice = text;
        noticeUntil = System.currentTimeMillis() + 6000;
    }

    // -------------------------------------------------------------- player

    public String id() {
        return id;
    }

    /** Id of the shared board this game is played on, or null. */
    public String boardId() {
        return board;
    }

    public int spectators() {
        return spectators;
    }

    public boolean isSpectator() {
        return side < 0;
    }

    @Override
    public int playerSide() {
        return side;
    }

    @Override
    public GameRecord.Source source() {
        return ranked ? GameRecord.Source.ONLINE_RANKED : GameRecord.Source.ONLINE_FRIENDLY;
    }

    @Override
    public boolean isRanked() {
        return ranked;
    }

    @Override
    protected boolean runsOwnClock() {
        return false;
    }

    @Override
    protected long now() {
        // The game goes on while a menu pauses a singleplayer world.
        return System.nanoTime() / 1_000_000;
    }

    /** A checkmate on the board counts once the server has announced it. */
    @Override
    public boolean isOver() {
        return finished;
    }

    @Override
    public boolean controls(int s) {
        return s == side && !isOver() && !isClosed() && game.sideToMove() == side && unconfirmed < 0 && online.isOnline();
    }

    @Override
    public boolean play(int move) {
        if (!controls(game.sideToMove()) || !game.position().isLegal(move)) {
            return false;
        }
        int ply = game.size();
        // Shown at once; the server confirms the move or sends the true position.
        game.play(move, clock.isUnlimited() ? -1 : clock.remaining(side, now()));
        clock.stop(now());
        unconfirmed = ply;
        online.send(new ClientMessage.Move(id, ply, Move.uci(move)));
        return true;
    }

    @Override
    public void resign() {
        if (isSpectator()) {
            Chess.sessions().remove(this);
        } else if (!isOver()) {
            online.send(game.size() < 2 ? new ClientMessage.Abort(id) : new ClientMessage.Resign(id));
        }
    }

    @Override
    public boolean canOfferDraw() {
        return !isSpectator() && super.canOfferDraw() && drawOffer < 0;
    }

    @Override
    public void offerDraw() {
        online.send(new ClientMessage.OfferDraw(id));
    }

    @Override
    public boolean hasDrawOffer() {
        return !isOver() && !isSpectator() && drawOffer == (side ^ 1);
    }

    @Override
    public void declineDraw() {
        drawOffer = -1;
        online.send(new ClientMessage.DeclineDraw(id));
    }

    @Override
    public boolean canRematch() {
        return isOver() && !isSpectator() && rematchOffer != side && online.isOnline();
    }

    /** The opponent wants another game. */
    public boolean hasRematchOffer() {
        return isOver() && !isSpectator() && rematchOffer == (side ^ 1);
    }

    @Override
    public void rematch() {
        online.send(new ClientMessage.Rematch(id));
    }

    public void react(int phrase) {
        online.send(new ClientMessage.React(id, phrase));
    }

    /** New rating minus old rating of a side after a ranked game, or null. */
    public Integer ratingChange(int s) {
        return before == null || after == null ? null : after[s] - before[s];
    }

    @Override
    public String detail(int s) {
        if (ratings[s] <= 0) {
            return names[s].startsWith("~") ? "Guest" : "";
        }
        Integer change = ratingChange(s);
        return change == null ? String.valueOf(ratings[s]) : before[s] + " → " + after[s];
    }

    @Override
    public String notice() {
        if (!isOver()) {
            for (int s = 0; s < 2; s++) {
                long left = absentUntil[s] - System.currentTimeMillis();
                if (left > 0) {
                    return names[s] + " lost the connection (" + left / 1000 + " s to come back).";
                }
            }
            if (!online.isOnline()) {
                return "Connection lost. Reconnecting…";
            }
        } else if (hasRematchOffer()) {
            return names[side ^ 1] + " would like a rematch!";
        } else if (rematchOffer == side && side >= 0) {
            return "Rematch offered. Waiting for " + names[side ^ 1] + "…";
        }
        if (System.currentTimeMillis() < noticeUntil) {
            return notice;
        }
        Integer change = side < 0 ? null : ratingChange(side);
        return change == null ? null : String.format(Locale.ROOT, "%s rating %d (%+d)", control.category().label(), after[side], change);
    }

    @Override
    public void close() {
        if (!isClosed() && isSpectator() && board == null) {
            online.send(new ClientMessage.Unwatch(id));
        }
        super.close();
    }

    /** Spectated games stay out of the player's library. */
    @Override
    public boolean isStored() {
        return !isSpectator();
    }

    @Override
    public String status() {
        if (!isOver() && !isSpectator() && game.size() < 2 && !clock.isUnlimited()) {
            return game.sideToMove() == side ? "Your move · the clock starts afterwards" : "Waiting for " + names[side ^ 1];
        }
        return super.status();
    }

    @Override
    protected GameRecord record() {
        Integer change = side < 0 ? null : ratingChange(side);
        GameRecord r = super.record();
        return change == null ? r : r.withRatingDiff(change);
    }
}
