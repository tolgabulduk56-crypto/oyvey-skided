package dev.ultimatechess.client.world;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.Settings;
import dev.ultimatechess.client.Settings.WoodType;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.model.PieceStyle;

/** Materials of one board. Travels as a short text to other players, so everyone sees the owner's choice. */
public record BoardLook(WoodType wood, PieceStyle pieces, int white, int black, int glow) {
    public static BoardLook current(BoardKind kind) {
        Settings s = Chess.settings();
        return new BoardLook(s.wood, kind == BoardKind.ELECTRIC ? s.electricStyle : s.pieceStyle, Colors.parse(s.whiteColor, 0xFFF0DDB6),
                Colors.parse(s.blackColor, 0xFF4A3024), Colors.parse(s.glowColor, 0xFF38D6FF));
    }

    public String encode() {
        return wood.name() + ";" + pieces.name() + ";" + Colors.hex(white) + ";" + Colors.hex(black) + ";" + Colors.hex(glow);
    }

    /** Reads a look; everything unknown falls back to the player's own choice. */
    public static BoardLook decode(String text, BoardKind kind) {
        BoardLook d = current(kind);
        String[] p = text == null ? new String[0] : text.split(";");
        if (p.length < 5) {
            return d;
        }
        return new BoardLook(find(WoodType.values(), p[0], d.wood), find(PieceStyle.values(), p[1], d.pieces), Colors.parse(p[2], d.white),
                Colors.parse(p[3], d.black), Colors.parse(p[4], d.glow));
    }

    private static <T extends Enum<T>> T find(T[] all, String name, T fallback) {
        for (T t : all) {
            if (t.name().equals(name)) {
                return t;
            }
        }
        return fallback;
    }
}
