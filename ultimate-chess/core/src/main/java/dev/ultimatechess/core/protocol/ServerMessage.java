package dev.ultimatechess.core.protocol;

import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.RatingCategory;
import java.util.List;
import java.util.Map;

/** Everything a server may send. */
public sealed interface ServerMessage {
    /** Asks the client to prove its account by joining {@code serverId} at Mojang's session service. */
    record Challenge(String serverId) implements ServerMessage {
    }

    /** Login finished. */
    record Welcome(String name, boolean guest, String server, int online, Map<RatingCategory, RatingInfo> ratings) implements ServerMessage {
    }

    /** A request failed. {@code fatal} errors are followed by a disconnect. */
    record Problem(String code, String message, boolean fatal) implements ServerMessage {
    }

    record Pong(long time) implements ServerMessage {
    }

    record Online(int players, int games) implements ServerMessage {
    }

    /** Matchmaking state; {@code searching} is false once the search ended. */
    record Seeking(boolean searching, int base, int increment, boolean ranked, int range) implements ServerMessage {
    }

    record Invited(String id, String from, int rating, int base, int increment, int color) implements ServerMessage {
    }

    record InviteSent(String id, String to, int base, int increment) implements ServerMessage {
    }

    /** An invitation is no longer open. */
    record InviteClosed(String id, String reason) implements ServerMessage {
    }

    /** Complete state of a game. {@code side} is the receiver's side, or -1 for spectators. */
    record Game(GameInfo game, int side) implements ServerMessage {
    }

    /** {@code clocks} hold White's and Black's remaining milliseconds at the time of sending. */
    record Moved(String game, int ply, String uci, long[] clocks) implements ServerMessage {
    }

    /** {@code before} and {@code after} hold both ratings of a ranked game and are null otherwise. */
    record Ended(String game, GameResult result, EndReason reason, long[] clocks, int[] before, int[] after) implements ServerMessage {
    }

    record DrawOffered(String game, int side) implements ServerMessage {
    }

    record DrawDeclined(String game) implements ServerMessage {
    }

    record RematchOffered(String game, int side) implements ServerMessage {
    }

    /** A player lost the connection ({@code secondsLeft} to come back) or returned. */
    record Presence(String game, int side, boolean connected, int secondsLeft) implements ServerMessage {
    }

    record Reacted(String game, int side, int phrase) implements ServerMessage {
    }

    record Games(List<GameInfo> games) implements ServerMessage {
    }

    record Leaderboard(RatingCategory category, List<Rank> top, Rank you) implements ServerMessage {
    }

    record Profile(String name, long since, Map<RatingCategory, RatingInfo> ratings, List<HistoryEntry> recent) implements ServerMessage {
    }

    record History(String name, int offset, int total, List<HistoryEntry> games) implements ServerMessage {
    }

    record Replay(GameInfo game, long time) implements ServerMessage {
    }

    record Room(String key, List<BoardInfo> boards) implements ServerMessage {
    }

    record Board(BoardInfo board) implements ServerMessage {
    }

    record BoardRemoved(String id) implements ServerMessage {
    }

    // -------------------------------------------------------- shared parts

    /**
     * Rating of one category.
     *
     * @param history rating after each of the latest ranked games, oldest first
     */
    record RatingInfo(int rating, int deviation, int highest, int wins, int losses, int draws, List<Integer> history) {
        public boolean provisional() {
            return deviation > 110;
        }

        public int games() {
            return wins + losses + draws;
        }
    }

    /** One row of a leaderboard. */
    record Rank(int place, String name, int rating, int games) {
    }

    /** One finished game in a player's history. */
    record HistoryEntry(String id, long time, String white, String black, int whiteRating, int blackRating, int base, int increment,
                        boolean ranked, GameResult result, EndReason reason, int plies) {
    }

    /**
     * A running or finished game.
     *
     * @param moves   UCI moves separated by spaces
     * @param clocks  remaining milliseconds of both sides
     * @param running side whose clock is running, or -1
     */
    record GameInfo(String id, String white, String black, int whiteRating, int blackRating, int base, int increment, boolean ranked,
                    String moves, long[] clocks, int running, GameResult result, EndReason reason, String board, int spectators) {
    }
}
