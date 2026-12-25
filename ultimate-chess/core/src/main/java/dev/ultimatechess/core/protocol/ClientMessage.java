package dev.ultimatechess.core.protocol;

import dev.ultimatechess.core.chess.RatingCategory;

/** Everything a client may send. The server validates each field; clients are never trusted. */
public sealed interface ClientMessage {
    /** First message. A guest skips the account check and cannot play ranked games. */
    record Hello(int protocol, String mod, String name, boolean guest) implements ClientMessage {
    }

    /** Sent after the client registered the challenge with Mojang's session service. */
    record Authenticate() implements ClientMessage {
    }

    record Ping(long time) implements ClientMessage {
    }

    /** Enters matchmaking. Ranked and friendly players never meet in the same queue. */
    record Seek(int base, int increment, boolean ranked) implements ClientMessage {
    }

    record CancelSeek() implements ClientMessage {
    }

    /** Challenges a player to a friendly game. {@code color}: 0 white, 1 black, 2 random. */
    record Invite(String to, int base, int increment, int color) implements ClientMessage {
    }

    record AnswerInvite(String id, boolean accept) implements ClientMessage {
    }

    record CancelInvite(String id) implements ClientMessage {
    }

    record Move(String game, int ply, String uci) implements ClientMessage {
    }

    record Resign(String game) implements ClientMessage {
    }

    /** Offers a draw or accepts the opponent's offer. */
    record OfferDraw(String game) implements ClientMessage {
    }

    record DeclineDraw(String game) implements ClientMessage {
    }

    /** Leaves a game in which not both players have moved yet. */
    record Abort(String game) implements ClientMessage {
    }

    /** Offers or accepts a rematch with swapped colors. */
    record Rematch(String game) implements ClientMessage {
    }

    /** One of the predefined phrases in {@link Reactions}. */
    record React(String game, int phrase) implements ClientMessage {
    }

    record Watch(String game) implements ClientMessage {
    }

    record Unwatch(String game) implements ClientMessage {
    }

    record ListGames() implements ClientMessage {
    }

    record GetLeaderboard(RatingCategory category) implements ClientMessage {
    }

    record GetProfile(String name) implements ClientMessage {
    }

    record GetHistory(String name, int offset) implements ClientMessage {
    }

    record GetGame(String id) implements ClientMessage {
    }

    /** Enters the room of a Minecraft world, see {@link WorldRoom}. Leaves the previous one. */
    record JoinRoom(String key) implements ClientMessage {
    }

    record LeaveRoom() implements ClientMessage {
    }

    /** Creates or changes one of the sender's own boards. */
    record PutBoard(BoardInfo board) implements ClientMessage {
    }

    record RemoveBoard(String id) implements ClientMessage {
    }

    /** Shows everyone in the room what the owner plays or replays on a board; null clears it. */
    record ShowDemo(String board, BoardInfo.Demo demo) implements ClientMessage {
    }

    /** Takes a seat (0 white, 1 black) or leaves the board (-1). */
    record Sit(String board, int side) implements ClientMessage {
    }

    /** Seated players agree on starting; the game begins once both have sent the same time control. */
    record Ready(String board, int base, int increment) implements ClientMessage {
    }
}
