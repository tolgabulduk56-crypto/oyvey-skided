package dev.ultimatechess.client.chesscom;

import dev.ultimatechess.client.game.BoardSource;
import dev.ultimatechess.client.game.ReplaySource;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.San;
import dev.ultimatechess.core.chesscom.ChessComClient;
import dev.ultimatechess.core.library.GameRecord;
import java.util.List;

/**
 * What a Chess.com board shows: the latest finished games one after the other, or a Daily game that is
 * still being played and moves on as soon as Chess.com reports the next move.
 */
public final class ChessComSource implements BoardSource {
    private final ChessComAccount account;
    private int revision;
    private boolean daily;
    private int index;
    private ReplaySource replay;
    private ChessComClient.OngoingGame ongoing;
    private ChessGame position;

    private ChessComSource(ChessComAccount account) {
        this.account = account;
        this.revision = account.revision();
        this.daily = !account.ongoing().isEmpty();
        select(0);
    }

    /** @return null when there is nothing to show */
    public static ChessComSource of(ChessComAccount account) {
        return account.ongoing().isEmpty() && account.latest().isEmpty() ? null : new ChessComSource(account);
    }

    // -------------------------------------------------------------- choice

    public boolean isDaily() {
        return daily;
    }

    /** Switches between games in progress and finished games. */
    public void setDaily(boolean d) {
        if (d != daily && !(d ? account.ongoing().isEmpty() : account.latest().isEmpty())) {
            daily = d;
            select(0);
        }
    }

    public int count() {
        return daily ? account.ongoing().size() : account.latest().size();
    }

    /** Number of the shown game, or -1 when it is not one of the latest games. */
    public int index() {
        return index;
    }

    /** Shows the next or the previous game. */
    public void skip(int step) {
        select(Math.floorMod(index + step, count()));
    }

    private void select(int i) {
        index = i;
        if (daily) {
            ongoing = account.ongoing().get(i);
            position = ongoing.toGame();
        } else {
            play(account.latest().get(i));
        }
    }

    /** Replays a certain game from its start. */
    public void show(GameRecord g) {
        daily = false;
        index = account.latest().indexOf(g);
        play(g);
    }

    private void play(GameRecord g) {
        replay = new ReplaySource(g, false);
        replay.setPlaying(true);
    }

    /** The finished game being shown; null while a Daily game is shown. */
    public ReplaySource replay() {
        return daily ? null : replay;
    }

    /** The Daily game being shown; null while a finished game is shown. */
    public ChessComClient.OngoingGame ongoing() {
        return daily ? ongoing : null;
    }

    // ---------------------------------------------------------------- tick

    @Override
    public void tick() {
        if (revision != account.revision()) {
            revision = account.revision();
            update();
        }
        if (!daily) {
            boolean playing = replay.isPlaying();
            replay.tick();
            if (playing && !replay.isPlaying() && count() > 0) {
                skip(1);
            }
        }
    }

    /** Follows changed lists without disturbing what is being watched. */
    private void update() {
        if (daily) {
            List<ChessComClient.OngoingGame> list = account.ongoing();
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).url().equals(ongoing.url())) {
                    index = i;
                    if (!list.get(i).equals(ongoing)) {
                        ongoing = list.get(i);
                        position = ongoing.toGame();
                    }
                    return;
                }
            }
            // The game is over, so it is the latest finished one now.
            daily = !list.isEmpty();
            if (count() > 0) {
                select(0);
            }
        } else {
            index = account.latest().indexOf(replay.record());
        }
    }

    // -------------------------------------------------------------- source

    @Override
    public ChessGame game() {
        return daily ? position : replay.game();
    }

    @Override
    public int shownPly() {
        return daily ? position.size() : replay.shownPly();
    }

    @Override
    public Position position() {
        return daily ? position.position() : replay.position();
    }

    @Override
    public String name(int side) {
        return daily ? side == Position.WHITE ? ongoing.white() : ongoing.black() : replay.name(side);
    }

    @Override
    public String detail(int side) {
        return daily ? "" : replay.detail(side);
    }

    @Override
    public long clock(int side) {
        return daily ? -1 : replay.clock(side);
    }

    @Override
    public String status() {
        return daily ? San.sideName(ongoing.turn()) + " to move" + left(ongoing.moveBy()) : replay.status();
    }

    /** Text for the time left until a moment in epoch seconds; Chess.com sends 0 while a player is on vacation. */
    public static String left(long until) {
        long s = until - System.currentTimeMillis() / 1000;
        if (until <= 0 || s <= 0) {
            return "";
        }
        long hours = s / 3600;
        return " · " + (hours >= 48 ? hours / 24 + " days left" : hours >= 2 ? hours + " hours left" : Math.max(1, s / 60) + " min left");
    }
}
