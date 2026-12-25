package dev.ultimatechess.client.model;

/** Shapes of the three-dimensional pieces. */
public enum PieceStyle {
    STAUNTON("Staunton"), MODERN("Modern"), BLOCKY("Blocky");

    public final String title;

    PieceStyle(String title) {
        this.title = title;
    }
}
