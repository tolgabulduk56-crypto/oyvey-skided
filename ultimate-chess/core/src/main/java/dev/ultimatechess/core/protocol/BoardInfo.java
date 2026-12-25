package dev.ultimatechess.core.protocol;

/**
 * A chessboard standing in a Minecraft world.
 *
 * @param kind      "wood" or "electric"
 * @param yaw       direction White looks at, in degrees
 * @param scale     edge length of the board in blocks
 * @param look      appearance chosen by the owner, opaque to the server
 * @param seats     names of the seated players (white, black); entries may be null
 * @param game      id of the running or last game, or null
 * @param offer     proposed time control "seconds+increment", or null
 * @param offeredBy side that made the proposal, or -1
 */
public record BoardInfo(String id, String owner, String kind, double x, double y, double z, float yaw, float scale, String look,
                        String[] seats, String game, String offer, int offeredBy) {
    public BoardInfo withState(String ownerName, String[] newSeats, String newGame, String newOffer, int newOfferedBy) {
        return new BoardInfo(id, ownerName, kind, x, y, z, yaw, scale, look, newSeats, newGame, newOffer, newOfferedBy);
    }
}
