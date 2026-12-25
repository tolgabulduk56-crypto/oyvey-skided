package dev.ultimatechess.client.gfx;

/** A typeface weight and a size in layout units. */
public record TextStyle(Font font, float size) {
    public static final TextStyle DISPLAY = new TextStyle(Font.BOLD, 30);
    public static final TextStyle TITLE = new TextStyle(Font.BOLD, 22);
    public static final TextStyle HEADING = new TextStyle(Font.SEMIBOLD, 16);
    public static final TextStyle STRONG = new TextStyle(Font.SEMIBOLD, 13.5f);
    public static final TextStyle BODY = new TextStyle(Font.REGULAR, 13.5f);
    public static final TextStyle SMALL = new TextStyle(Font.REGULAR, 12);
    public static final TextStyle SMALL_STRONG = new TextStyle(Font.SEMIBOLD, 12);
    public static final TextStyle CAPTION = new TextStyle(Font.SEMIBOLD, 10.5f);

    public float lineHeight() {
        return Math.round(size * 1.42f);
    }

    public TextStyle size(float s) {
        return new TextStyle(font, s);
    }
}
