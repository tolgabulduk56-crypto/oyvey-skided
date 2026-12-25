package dev.ultimatechess.core.protocol;

import dev.ultimatechess.core.chess.TimeControl;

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
 * @param demo      a game the owner shows on the board without the server's help, or null
 */
public record BoardInfo(String id, String owner, String kind, double x, double y, double z, float yaw, float scale, String look,
                        String[] seats, String game, String offer, int offeredBy, Demo demo) {
    /**
     * A game against the computer, between two people at one computer, or a replay. It is only for
     * looking at: the server neither checks nor stores it.
     *
     * @param fen   start position, or null for the normal one
     * @param moves UCI moves separated by spaces
     */
    public record Demo(String white, String black, String fen, String moves, String status) {
        public boolean isValid() {
            return white != null && white.length() <= 40 && black != null && black.length() <= 40 && (fen == null || fen.length() <= 100)
                    && moves != null && moves.length() <= 5000 && moves.matches("[a-h1-8nbrq ]*") && status != null && status.length() <= 80;
        }
    }

    /** The time control one of the seated players proposes, or null. */
    public TimeControl proposal() {
        if (offer == null || !offer.matches("\\d{1,5}\\+\\d{1,3}")) {
            return null;
        }
        String[] p = offer.split("\\+");
        try {
            return new TimeControl(Integer.parseInt(p[0]), Integer.parseInt(p[1]));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public BoardInfo withState(String ownerName, String[] newSeats, String newGame, String newOffer, int newOfferedBy) {
        return new BoardInfo(id, ownerName, kind, x, y, z, yaw, scale, look, newSeats, newGame, newOffer, newOfferedBy, demo);
    }

    public BoardInfo withDemo(Demo d) {
        return new BoardInfo(id, owner, kind, x, y, z, yaw, scale, look, seats, game, offer, offeredBy, d);
    }
}
