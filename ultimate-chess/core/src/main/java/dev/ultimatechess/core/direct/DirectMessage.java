package dev.ultimatechess.core.direct;

import dev.ultimatechess.core.chess.TimeControl;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Messages for games between two players of the same Minecraft server when there is no chess server.
 * They travel as private chat messages: a readable text followed by the data in braces, for example
 * {@code [UChess] 2. Nf3 {k3f9 2 g1f3 5912}}.
 */
public sealed interface DirectMessage {
    String MARK = "[UChess]";
    Pattern DATA = Pattern.compile("\\{([a-z0-9]{4}(?: [A-Za-z0-9_.+-]{1,20}){1,10})}");
    int ID_LENGTH = 4;

    /** Random part shared by all messages of a game. */
    String game();

    /** Data between the braces, without the game id. */
    String data();

    /** Text for players who do not have the mod. */
    String text();

    /**
     * An invitation.
     *
     * @param to    name of the invited player, so that a copy in public chat invites nobody else
     * @param color side of the invited player: 0 white, 1 black
     * @param place where the board stands, or null
     */
    record Invite(String game, String to, int base, int increment, int color, Place place) implements DirectMessage {
        @Override
        public String data() {
            return "invite " + to + " " + base + "+" + increment + " " + (color == 0 ? "w" : "b") + (place == null ? "" : " " + place.encode());
        }

        @Override
        public String text() {
            TimeControl t = new TimeControl(base, increment);
            return "Chess? " + (t.isUnlimited() ? "No clock" : t.label()) + ", you play " + (color == 0 ? "White" : "Black") + ". Needs the Ultimate Chess mod.";
        }
    }

    record Accept(String game) implements DirectMessage {
        @Override
        public String data() {
            return "accept";
        }

        @Override
        public String text() {
            return "I accept, let's play!";
        }
    }

    record Decline(String game) implements DirectMessage {
        @Override
        public String data() {
            return "decline";
        }

        @Override
        public String text() {
            return "No chess right now, thanks.";
        }
    }

    /**
     * @param ply    number of half moves before this one
     * @param san    move as people write it; only for the readable text
     * @param clock  the mover's remaining time in milliseconds after the move, -1 without a clock
     */
    record Move(String game, int ply, String uci, long clock, String san) implements DirectMessage {
        @Override
        public String data() {
            return ply + " " + uci + (clock < 0 ? "" : " " + (clock + 50) / 100);
        }

        @Override
        public String text() {
            return ply / 2 + 1 + (ply % 2 == 0 ? ". " : "... ") + (san == null ? uci : san);
        }
    }

    /** One's own time is over. */
    record Flag(String game) implements DirectMessage {
        @Override
        public String data() {
            return "flag";
        }

        @Override
        public String text() {
            return "My time is up.";
        }
    }

    record Resign(String game) implements DirectMessage {
        @Override
        public String data() {
            return "resign";
        }

        @Override
        public String text() {
            return "I resign.";
        }
    }

    /** Offers a draw, or accepts one that was offered. */
    record Draw(String game) implements DirectMessage {
        @Override
        public String data() {
            return "draw";
        }

        @Override
        public String text() {
            return "Draw?";
        }
    }

    record NoDraw(String game) implements DirectMessage {
        @Override
        public String data() {
            return "nodraw";
        }

        @Override
        public String text() {
            return "I would like to play on.";
        }
    }

    /** Asks for the moves after a number of half moves. */
    record Sync(String game, int size) implements DirectMessage {
        @Override
        public String data() {
            return "sync " + size;
        }

        @Override
        public String text() {
            return "Please repeat the last move.";
        }
    }

    /** Offers another game with changed colors, or accepts one. */
    record Rematch(String game) implements DirectMessage {
        @Override
        public String data() {
            return "rematch";
        }

        @Override
        public String text() {
            return "Rematch?";
        }
    }

    /** Position of the inviting player's board. */
    record Place(String kind, double x, double y, double z, float yaw, float size) {
        String encode() {
            return String.format(Locale.ROOT, "%s %.2f %.2f %.2f %.0f %.1f", kind, x, y, z, yaw, size);
        }

        boolean isValid() {
            return kind.matches("[a-z]{1,16}") && Math.abs(x) < 3.1e7 && Math.abs(z) < 3.1e7 && Math.abs(y) < 5000 && Math.abs(yaw) <= 360 && size >= 0.5f && size <= 16;
        }
    }

    /** The complete chat text. */
    default String encode() {
        return MARK + " " + text() + " {" + game() + " " + data() + "}";
    }

    /** Id of the game after a rematch; both players calculate the same one. */
    static String next(String game) {
        long n = Long.parseLong(game, 36);
        String s = Long.toString((n * 31 + 7) % 1_679_616, 36);
        return "0".repeat(ID_LENGTH - s.length()) + s;
    }

    /** Reads a message from a line of chat; null when there is none or when it is not well-formed. */
    static DirectMessage parse(String line) {
        int mark = line.indexOf(MARK);
        if (mark < 0 || line.length() > 400) {
            return null;
        }
        Matcher m = DATA.matcher(line);
        if (!m.find(mark)) {
            return null;
        }
        String[] p = m.group(1).split(" ");
        String id = p[0];
        try {
            return switch (p[1]) {
                case "accept" -> p.length == 2 ? new Accept(id) : null;
                case "decline" -> p.length == 2 ? new Decline(id) : null;
                case "flag" -> p.length == 2 ? new Flag(id) : null;
                case "resign" -> p.length == 2 ? new Resign(id) : null;
                case "draw" -> p.length == 2 ? new Draw(id) : null;
                case "nodraw" -> p.length == 2 ? new NoDraw(id) : null;
                case "rematch" -> p.length == 2 ? new Rematch(id) : null;
                case "sync" -> p.length == 3 && p[2].matches("\\d{1,4}") ? new Sync(id, Integer.parseInt(p[2])) : null;
                case "invite" -> invite(id, p);
                default -> move(id, p);
            };
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static DirectMessage invite(String id, String[] p) {
        if (p.length != 5 && p.length != 11 || !p[2].matches("[A-Za-z0-9_]{1,16}") || !p[3].matches("\\d{1,5}\\+\\d{1,3}") || !p[4].matches("[wb]")) {
            return null;
        }
        String[] t = p[3].split("\\+");
        TimeControl control = new TimeControl(Integer.parseInt(t[0]), Integer.parseInt(t[1]));
        Place place = null;
        if (p.length == 11) {
            place = new Place(p[5], Double.parseDouble(p[6]), Double.parseDouble(p[7]), Double.parseDouble(p[8]), Float.parseFloat(p[9]), Float.parseFloat(p[10]));
            if (!place.isValid()) {
                return null;
            }
        }
        return new Invite(id, p[2], control.baseSeconds(), control.incrementSeconds(), p[4].equals("w") ? 0 : 1, place);
    }

    private static DirectMessage move(String id, String[] p) {
        if (p.length < 3 || p.length > 4 || !p[1].matches("\\d{1,4}") || !p[2].matches("[a-h][1-8][a-h][1-8][nbrq]?") || p.length == 4 && !p[3].matches("\\d{1,8}")) {
            return null;
        }
        return new Move(id, Integer.parseInt(p[1]), p[2], p.length == 3 ? -1 : Long.parseLong(p[3]) * 100, null);
    }
}
