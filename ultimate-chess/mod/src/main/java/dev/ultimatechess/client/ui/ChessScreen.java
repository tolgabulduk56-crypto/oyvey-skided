package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.Keys;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.ui.pages.LibraryPage;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;

/** The full screen interface: sidebar on the left, the selected page on the right. */
public final class ChessScreen extends UiScreen {
    private static final Ui UI = new Ui();
    private static Section section = Section.PLAY;

    private final Screen parent;
    private final long openedAt = System.nanoTime();

    public ChessScreen(Screen parent) {
        super("Ultimate Chess", UI);
        this.parent = parent;
    }

    public static void open(Section s) {
        show(s);
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof ChessScreen)) {
            mc.setScreen(new ChessScreen(mc.screen));
        }
    }

    /** Whether a game may bring itself to the front without closing something the player needs. */
    public static boolean mayInterrupt() {
        Screen s = Minecraft.getInstance().screen;
        return s == null || s instanceof ChessScreen || s instanceof ChatScreen;
    }

    /** Switches the page without opening the screen. */
    public static void show(Section s) {
        if (section != s) {
            section = s;
            UI.closeOverlays();
        }
        s.page().opened();
    }

    public static Section section() {
        return section;
    }

    public static boolean isShowing(Section s) {
        return section == s && Minecraft.getInstance().screen instanceof ChessScreen;
    }

    @Override
    protected void init() {
        section.page().opened();
    }

    @Override
    protected void draw(Ui ui) {
        Canvas c = ui.c;
        c.alpha(Math.min(1, (System.nanoTime() - openedAt) / 1.4e8f));
        boolean inWorld = Minecraft.getInstance().level != null;
        c.rect(0, 0, ui.width(), ui.height(), inWorld ? Colors.alpha(Theme.BACKGROUND, 0.955f) : Theme.BACKGROUND);
        boolean wide = ui.width() >= 1180;
        float side = wide ? 204 : 60;
        sidebar(new Rect(0, 0, side, ui.height()), wide);
        section.page().render(ui, new Rect(side, 0, ui.width() - side, ui.height()).inset(24, 20));
    }

    private void sidebar(Rect r, boolean wide) {
        Canvas c = ui.c;
        c.rect(r.x(), r.y(), r.w(), r.h(), Theme.SIDEBAR);
        c.rect(r.right() - 1, r.y(), 1, r.h(), Theme.BORDER);
        c.icon("crown", wide ? 30 : r.cx(), 33, 24, Theme.ACCENT);
        if (wide) {
            c.textCentered("Ultimate Chess", 50, 33, TextStyle.HEADING, Theme.TEXT);
        }
        Section[] all = Section.values();
        float row = Math.min(42, (r.h() - 130) / all.length);
        for (int i = 0; i < all.length; i++) {
            Section s = all[i];
            Rect b = new Rect(r.x() + 9, 66 + i * row, r.w() - 18, row - 3);
            boolean on = s == section;
            float hot = ui.animate(s, ui.hover(b), 18);
            c.round(b.x(), b.y(), b.w(), b.h(), 8, on ? Theme.RAISED : Colors.alpha(Theme.RAISED, 0.7f * hot));
            if (on) {
                c.round(b.x(), b.y() + b.h() * 0.25f, 3, b.h() * 0.5f, 1.5f, Theme.ACCENT);
            }
            int color = on ? Theme.TEXT : Colors.mix(Theme.MUTED, Theme.TEXT, hot);
            c.icon(s.icon, wide ? b.x() + 22 : b.cx(), b.cy(), 18, on ? Theme.ACCENT : color);
            if (wide) {
                c.label(s.title, b.x() + 42, b.y(), b.w() - 46, b.h(), on ? TextStyle.STRONG : TextStyle.BODY, color, Align.LEFT);
            } else {
                ui.tooltip(b, s.title);
            }
            if (ui.click(s, b)) {
                show(s);
            }
        }
        Rect close = new Rect(r.x() + 9, r.h() - 46, r.w() - 18, 34);
        if (ui.button(close, wide ? "Back to game" : "", "log-out", Ui.Kind.GHOST)) {
            onClose();
        }
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        LibraryPage.importFiles(files);
        show(Section.LIBRARY);
    }

    @Override
    protected boolean closes(KeyEvent e) {
        return e.isEscape() || Keys.MENU.matches(e);
    }

    @Override
    public void onClose() {
        UI.closeOverlays();
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(mc.level != null ? null : parent);
    }
}
