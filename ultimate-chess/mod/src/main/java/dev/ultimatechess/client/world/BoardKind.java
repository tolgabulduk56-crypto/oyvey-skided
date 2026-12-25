package dev.ultimatechess.client.world;

/** The three kinds of boards that can stand in a world. */
public enum BoardKind {
    WOODEN("wood", "Wooden board", "armchair", "A turned table with two stools for games between friends."),
    ELECTRIC("electric", "Electric board", "zap", "A floating board of light: AI champions and online opponents."),
    CHESS_COM("chesscom", "Chess.com board", "monitor-play", "Replays your Chess.com games and shows your ratings.");

    public final String id;
    public final String title;
    public final String icon;
    public final String text;

    BoardKind(String id, String title, String icon, String text) {
        this.id = id;
        this.title = title;
        this.icon = icon;
        this.text = text;
    }

    public static BoardKind of(String id) {
        for (BoardKind k : values()) {
            if (k.id.equals(id)) {
                return k;
            }
        }
        return WOODEN;
    }
}
