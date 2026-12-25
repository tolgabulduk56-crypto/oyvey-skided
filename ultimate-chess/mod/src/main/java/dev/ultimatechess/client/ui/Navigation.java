package dev.ultimatechess.client.ui;

/** Links between pages. */
public final class Navigation {
    private Navigation() {
    }

    public static void review(String recordId) {
        ChessScreen.open(Section.PLAY);
    }

    public static void champions() {
        ChessScreen.open(Section.CHAMPIONS);
    }

    public static void invite() {
        ChessScreen.open(Section.PLAY);
    }
}
