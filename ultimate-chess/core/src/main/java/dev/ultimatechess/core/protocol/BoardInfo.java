package dev.ultimatechess.core.protocol;

/**
 * A chessboard standing in a Minecraft world.
 *
 * @param kind  "wood" or "electric"
 * @param yaw   direction White looks at, in degrees
 * @param scale size of the board in blocks
 * @param look  appearance chosen by the owner, opaque to the server
 * @param seats names of the seated players (white, black), or null
 * @param game  id of the running or last game, or null
 */
public record BoardInfo(String id, String owner, String kind, double x, double y, double z, float yaw, float scale, String look,
                        String[] seats, String game) {
    public BoardInfo withState(String ownerName, String[] newSeats, String newGame) {
        return new BoardInfo(id, ownerName, kind, x, y, z, yaw, scale, look, newSeats, newGame);
    }
}
