package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Short messages in the corner, both in the interface and while playing Minecraft. */
public final class Toasts {
    private static final class Toast {
        final String icon;
        final String title;
        final String text;
        final int color;
        final BooleanSupplier relevant;
        final long since = System.currentTimeMillis();
        long until;

        Toast(String icon, String title, String text, int color, long millis, BooleanSupplier relevant) {
            this.icon = icon;
            this.title = title;
            this.text = text;
            this.color = color;
            this.relevant = relevant;
            this.until = since + millis;
        }
    }

    private static final List<Toast> TOASTS = new ArrayList<>();

    private Toasts() {
    }

    public static void show(String icon, String title, String text, int color) {
        show(icon, title, text, color, () -> true);
    }

    /**
     * Shows a message that goes away early once it is outdated, for example an answered invitation.
     *
     * @param relevant whether the message is still true; asked on the client thread
     */
    public static synchronized void show(String icon, String title, String text, int color, BooleanSupplier relevant) {
        TOASTS.removeIf(t -> t.title.equals(title) && t.text.equals(text));
        TOASTS.add(new Toast(icon, title, text, color, 4500 + 30L * text.length(), relevant));
        if (TOASTS.size() > 4) {
            TOASTS.remove(0);
        }
    }

    public static synchronized boolean isEmpty() {
        long now = System.currentTimeMillis();
        for (Toast t : TOASTS) {
            if (!t.relevant.getAsBoolean()) {
                t.until = Math.min(t.until, now + 300);
            }
        }
        TOASTS.removeIf(t -> now > t.until);
        return TOASTS.isEmpty();
    }

    public static synchronized void render(Canvas c, float width) {
        if (isEmpty()) {
            return;
        }
        float y = 14;
        for (Toast t : TOASTS) {
            long now = System.currentTimeMillis();
            float in = Math.min(1, (now - t.since) / 220f);
            float out = Math.min(1, (t.until - now) / 300f);
            float k = Math.max(0, Math.min(in, out));
            k = k * k * (3 - 2 * k);
            float w = 290;
            float h = 22 + TextStyle.STRONG.lineHeight() + (t.text.isEmpty() ? 0 : c.paragraphHeight(t.text, TextStyle.SMALL, w - 60));
            float x = width - 14 - w * k - (1 - k) * -20;
            float a = c.alpha();
            c.alpha(a * k);
            c.shadow(x, y + 3, w, h, 10, 12, 0x90000000);
            c.round(x, y, w, h, 10, 0xF5262A33);
            c.round(x, y + 8, 3, h - 16, 1.5f, t.color);
            c.icon(t.icon, x + 26, y + 11 + TextStyle.STRONG.lineHeight() / 2, 18, t.color);
            c.text(c.ellipsize(t.title, TextStyle.STRONG, w - 60), x + 46, y + 11, TextStyle.STRONG, Theme.TEXT);
            c.paragraph(t.text, x + 46, y + 11 + TextStyle.STRONG.lineHeight(), w - 60, TextStyle.SMALL, Colors.mix(Theme.MUTED, Theme.TEXT, 0.2f));
            c.alpha(a);
            y += (h + 10) * k;
        }
    }
}
