package dev.ultimatechess.client.ui;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.ultimatechess.client.Keys;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.GuiBatch;
import dev.ultimatechess.client.gfx.TextStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** The full screen interface: sidebar on the left, the selected page on the right. */
public final class ChessScreen extends Screen {
    private static final Ui UI = new Ui();
    private static Section section = Section.PLAY;

    private final Screen parent;
    private final long openedAt = System.nanoTime();

    public ChessScreen(Screen parent) {
        super(Component.literal("Ultimate Chess"));
        this.parent = parent;
    }

    public static void open(Section s) {
        show(s);
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof ChessScreen)) {
            mc.setScreen(new ChessScreen(mc.screen));
        }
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

    /** Pixels per layout unit: everything fits on a small window and grows with large ones. */
    static float scale(Window w) {
        return Math.max(0.8f, Math.min(w.getWidth() / 1280f, w.getHeight() / 720f));
    }

    @Override
    protected void init() {
        section.page().opened();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        Window w = minecraft.getWindow();
        float scale = scale(w);
        float px = (float) (minecraft.mouseHandler.xpos() * w.getWidth() / Math.max(1, w.getScreenWidth()));
        float py = (float) (minecraft.mouseHandler.ypos() * w.getHeight() / Math.max(1, w.getScreenHeight()));
        UI.mouse(px / scale, py / scale);
        UI.begin(w.getWidth(), w.getHeight(), scale);
        draw();
        UI.end();
        Toasts.render(UI.c, UI.width());
        if (UI.wantsHand()) {
            g.requestCursor(CursorTypes.POINTING_HAND);
        }
        GuiBatch.submit(g, UI.c, w.getGuiScale());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        // The interface brings its own background.
    }

    private void draw() {
        Canvas c = UI.c;
        float t = Math.min(1, (System.nanoTime() - openedAt) / 1.4e8f);
        c.alpha(t);
        boolean inWorld = minecraft.level != null;
        c.rect(0, 0, UI.width(), UI.height(), inWorld ? Colors.alpha(Theme.BACKGROUND, 0.955f) : Theme.BACKGROUND);
        boolean wide = UI.width() >= 1180;
        float side = wide ? 204 : 60;
        sidebar(new Rect(0, 0, side, UI.height()), wide);
        section.page().render(UI, new Rect(side, 0, UI.width() - side, UI.height()).inset(24, 20));
    }

    private void sidebar(Rect r, boolean wide) {
        Canvas c = UI.c;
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
            float hot = UI.animate(s, UI.hover(b), 18);
            c.round(b.x(), b.y(), b.w(), b.h(), 8, on ? Theme.RAISED : Colors.alpha(Theme.RAISED, 0.7f * hot));
            if (on) {
                c.round(b.x(), b.y() + b.h() * 0.25f, 3, b.h() * 0.5f, 1.5f, Theme.ACCENT);
            }
            int color = on ? Theme.TEXT : Colors.mix(Theme.MUTED, Theme.TEXT, hot);
            c.icon(s.icon, wide ? b.x() + 22 : b.cx(), b.cy(), 18, on ? Theme.ACCENT : color);
            if (wide) {
                c.label(s.title, b.x() + 42, b.y(), b.w() - 46, b.h(), on ? TextStyle.STRONG : TextStyle.BODY, color, Align.LEFT);
            } else {
                UI.tooltip(b, s.title);
            }
            if (UI.click(s, b)) {
                show(s);
            }
        }
        Rect close = new Rect(r.x() + 9, r.h() - 46, r.w() - 18, 34);
        if (UI.button(close, wide ? "Back to game" : "", "log-out", Ui.Kind.GHOST)) {
            onClose();
        }
    }

    // --------------------------------------------------------------- input

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubled) {
        if (e.button() <= 1) {
            UI.button(e.button() == 1, true);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        if (e.button() <= 1) {
            UI.button(e.button() == 1, false);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        UI.wheel((float) vertical);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (!UI.isTyping() && !UI.hasOverlay() && (e.isEscape() || Keys.MENU.matches(e))) {
            onClose();
        } else {
            UI.key(e);
        }
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        if (e.isAllowedChatCharacter()) {
            UI.type(e.codepointAsString());
        }
        return true;
    }

    @Override
    public void onClose() {
        UI.closeOverlays();
        minecraft.setScreen(minecraft.level != null ? null : parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
