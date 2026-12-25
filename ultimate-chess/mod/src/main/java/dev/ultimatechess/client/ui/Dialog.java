package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.TextStyle;

/** Box in the middle of the screen that has to be answered before the page can be used again. */
public abstract class Dialog implements Ui.Overlay {
    private final String title;
    private final float width;
    private final float height;

    protected Dialog(String title, float width, float height) {
        this.title = title;
        this.width = width;
        this.height = height;
    }

    /** A question with one action. */
    public static Dialog confirm(String title, String text, String action, Runnable run) {
        return new Dialog(title, 420, 180) {
            @Override
            protected void content(Ui ui, Rect r) {
                ui.c.paragraph(text, r.x(), r.y(), r.w(), TextStyle.BODY, Theme.MUTED);
                Rect row = r.bottom(36);
                if (ui.button(row.column(0, 2, 10), action, null, Ui.Kind.DANGER)) {
                    ui.close(this);
                    run.run();
                }
                if (ui.button(row.column(1, 2, 10), "Cancel", null, Ui.Kind.NORMAL)) {
                    ui.close(this);
                }
            }
        };
    }

    protected abstract void content(Ui ui, Rect r);

    @Override
    public Rect area(Ui ui) {
        float w = Math.min(width, ui.width() - 24);
        float h = Math.min(height, ui.height() - 24);
        return new Rect((ui.width() - w) / 2, (ui.height() - h) / 2, w, h);
    }

    @Override
    public boolean dims() {
        return true;
    }

    @Override
    public void render(Ui ui) {
        Rect r = area(ui);
        ui.c.shadow(r.x(), r.y() + 6, r.w(), r.h(), 12, 24, 0xB0000000);
        ui.c.round(r.x(), r.y(), r.w(), r.h(), 12, Theme.SURFACE);
        ui.c.border(r.x(), r.y(), r.w(), r.h(), 12, 1, Theme.HOVER);
        Rect in = r.inset(20, 16);
        ui.c.label(title, in.x(), in.y(), in.w() - 40, 26, TextStyle.HEADING, Theme.TEXT, Align.LEFT);
        if (ui.iconButton(new Rect(in.right() - 24, in.y(), 28, 28), "x", null)) {
            ui.close(this);
        }
        content(ui, in.below(40));
    }
}
