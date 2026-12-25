package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.core.chess.RatingCategory;
import dev.ultimatechess.core.chess.TimeControl;

/** Grid of the usual time controls plus unlimited and custom time. */
public final class TimeControlPicker {
    private static final int COLUMNS = 4;
    private final boolean presetsOnly;
    private TimeControl selected;
    private boolean custom;
    private float minutes = 10;
    private float increment = 0;

    public TimeControlPicker(TimeControl initial, boolean presetsOnly) {
        selected = initial;
        this.presetsOnly = presetsOnly;
    }

    public TimeControl value() {
        return selected;
    }

    public static int color(RatingCategory c) {
        return switch (c) {
            case BULLET -> Theme.ORANGE;
            case BLITZ -> Theme.ACCENT;
            case RAPID -> Theme.GREEN;
            case CLASSICAL -> Theme.BLUE;
        };
    }

    public static String icon(RatingCategory c) {
        return switch (c) {
            case BULLET -> "rocket";
            case BLITZ -> "zap";
            case RAPID -> "timer";
            case CLASSICAL -> "hourglass";
        };
    }

    public float height(boolean ranked) {
        int tiles = TimeControl.PRESETS.size() + (presetsOnly || ranked ? 0 : 2);
        int rows = (tiles + COLUMNS - 1) / COLUMNS;
        return rows * 58 + (rows - 1) * 8 + (custom && !ranked ? 70 : 0);
    }

    /** @param ranked hides everything that is not a preset */
    public void render(Ui ui, Rect area, boolean ranked) {
        if (ranked && (custom || !TimeControl.PRESETS.contains(selected))) {
            custom = false;
            selected = TimeControl.PRESETS.get(2);
        }
        boolean all = !presetsOnly && !ranked;
        int n = TimeControl.PRESETS.size();
        for (int i = 0; i < n + (all ? 2 : 0); i++) {
            Rect r = area.row(i / COLUMNS, 58, 8).column(i % COLUMNS, COLUMNS, 8);
            if (i < n) {
                TimeControl tc = TimeControl.PRESETS.get(i);
                if (tile(ui, r, tc.label(), tc.category().label(), icon(tc.category()), color(tc.category()), !custom && tc.equals(selected))) {
                    selected = tc;
                    custom = false;
                }
            } else if (i == n) {
                if (tile(ui, r, "No clock", "Unlimited", "sun", Theme.CYAN, !custom && selected.isUnlimited())) {
                    selected = TimeControl.UNLIMITED;
                    custom = false;
                }
            } else if (tile(ui, r, "Custom", custom ? selected.label() : "Your own", "settings", Theme.PURPLE, custom)) {
                custom = true;
            }
        }
        if (custom && all) {
            Rect row = area.bottom(58);
            Rect a = row.column(0, 2, 20);
            Rect b = row.column(1, 2, 20);
            ui.c.text("Minutes per side: " + (minutes < 1 ? "½" : String.valueOf(Math.round(minutes))), a.x(), a.y() + 4, TextStyle.SMALL, Theme.MUTED);
            ui.c.text("Increment: " + Math.round(increment) + " s", b.x(), b.y() + 4, TextStyle.SMALL, Theme.MUTED);
            minutes = Math.max(0.5f, ui.slider(a.below(26).top(24), "minutes" + hashCode(), minutes, 0, 90, 1));
            increment = ui.slider(b.below(26).top(24), "increment" + hashCode(), increment, 0, 60, 1);
            selected = new TimeControl(Math.round(minutes * 60), Math.round(increment));
        }
    }

    private static boolean tile(Ui ui, Rect r, String title, String sub, String icon, int color, boolean on) {
        Canvas c = ui.c;
        Object id = "tc" + title + Math.round(r.x()) + "/" + Math.round(r.y());
        float hot = ui.animate(id, ui.hover(r), 18);
        c.round(r.x(), r.y(), r.w(), r.h(), 8, on ? Colors.mix(Theme.RAISED, color, 0.22f) : Colors.mix(Theme.RAISED, Theme.HOVER, hot));
        if (on) {
            c.border(r.x(), r.y(), r.w(), r.h(), 8, 1.6f, color);
        }
        c.label(title, r.x(), r.y() + 9, r.w(), 20, TextStyle.HEADING, Theme.TEXT, Align.CENTER);
        float w = c.width(sub, TextStyle.SMALL) + 16;
        c.icon(icon, r.cx() - w / 2 + 5, r.y() + 41, 12, color);
        c.textCentered(sub, r.cx() - w / 2 + 16, r.y() + 41, TextStyle.SMALL, Theme.MUTED);
        return ui.click(id, r);
    }
}
