package dev.ultimatechess.client.ui;

/** One destination of the sidebar. Pages live as long as the game, so they keep their state. */
public abstract class Page {
    protected static final float GAP = 16;

    public abstract void render(Ui ui, Rect area);

    /** Called when the page is shown. */
    public void opened() {
    }
}
