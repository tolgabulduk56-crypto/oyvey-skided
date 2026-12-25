package dev.ultimatechess.server;

import dev.ultimatechess.core.chess.ChessClock;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.protocol.ServerMessage;
import java.util.LinkedHashSet;
import java.util.Set;

/** State of one running (or just finished) game. */
final class LiveGame {
    /** A participant; stays the same when the player reconnects with a new session. */
    static final class Player {
        final String name;
        final PlayerData account;
        final int rating;
        Session session;
        long lostAt = -1;

        Player(Session session, int rating) {
            this.name = session.name;
            this.account = session.account;
            this.rating = rating;
            this.session = session;
        }
    }

    final String id;
    final Player[] players;
    final TimeControl control;
    final boolean ranked;
    /** Id of the board in a world room this game is played on, or null. */
    final String board;
    final String room;
    final ChessGame game = new ChessGame();
    final ChessClock clock;
    final Set<Session> watchers = new LinkedHashSet<>();
    final StringBuilder moves = new StringBuilder();
    long turnStarted;
    long endedAt = -1;
    int drawOffer = -1;
    /** Ply of each side's last draw offer; a new one needs a few moves in between. */
    final int[] lastDrawOffer = {-100, -100};
    int rematchOffer = -1;

    LiveGame(String id, Player white, Player black, TimeControl control, boolean ranked, String room, String board, long now) {
        this.id = id;
        this.players = new Player[]{white, black};
        this.control = control;
        this.ranked = ranked;
        this.room = room;
        this.board = board;
        this.clock = new ChessClock(control);
        this.turnStarted = now;
    }

    int sideOf(Session s) {
        return players[0].session == s ? 0 : players[1].session == s ? 1 : -1;
    }

    boolean isOver() {
        return game.isOver();
    }

    /** Plays a legal move and switches the clock. Illegal moves change nothing. */
    boolean play(int move, long now) {
        if (isOver() || !game.position().isLegal(move)) {
            return false;
        }
        int side = game.sideToMove();
        boolean timed = !control.isUnlimited();
        if (timed && clock.running() == side) {
            clock.press(now);
        }
        game.play(move, timed ? clock.remaining(side, now) : -1);
        moves.append(moves.isEmpty() ? "" : " ").append(Move.uci(move));
        // Both players get their first move for free; White's clock starts with move two.
        if (timed && game.size() == 2) {
            clock.start(game.sideToMove(), now);
        }
        if (game.isOver()) {
            clock.stop(now);
        }
        turnStarted = now;
        drawOffer = -1;
        return true;
    }

    long[] clocks(long now) {
        return new long[]{clock.remaining(0, now), clock.remaining(1, now)};
    }

    ServerMessage.GameInfo info(long now) {
        return new ServerMessage.GameInfo(id, players[0].name, players[1].name, players[0].rating, players[1].rating, control.baseSeconds(),
                control.incrementSeconds(), ranked, moves.toString(), clocks(now), clock.running(), game.result(), game.reason(), board, watchers.size());
    }
}
