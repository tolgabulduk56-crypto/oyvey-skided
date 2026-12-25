package dev.ultimatechess.server;

import dev.ultimatechess.core.protocol.ServerMessage;
import java.util.Collection;
import java.util.List;

/** Persistence of the server. The default implementation uses plain files; a database can be plugged in here. */
public interface Storage extends AutoCloseable {
    /** A finished game with the account ids of both players (null for guests). */
    record StoredGame(ServerMessage.GameInfo game, long time, String whiteId, String blackId) {
    }

    PlayerData playerById(String id);

    PlayerData playerByName(String name);

    Collection<PlayerData> players();

    void savePlayer(PlayerData player);

    void saveGame(StoredGame game);

    /** @return null when the id is unknown */
    StoredGame game(String id);

    int gameCount(String playerId);

    /** Finished games of a player, newest first. */
    List<ServerMessage.HistoryEntry> history(String playerId, int offset, int limit);

    @Override
    void close();
}
