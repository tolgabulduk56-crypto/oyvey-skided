package dev.ultimatechess.client.ui;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.ultimatechess.client.gfx.GuiBatch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Connects a Minecraft screen with the {@link Ui} toolkit. */
public abstract class UiScreen extends Screen {
    protected final Ui ui;

    protected UiScreen(String title) {
        this(title, new Ui());
    }

    protected UiScreen(String title, Ui ui) {
        super(Component.literal(title));
        this.ui = ui;
    }

    protected abstract void draw(Ui ui);

    /** Pixels per layout unit: everything fits on a small window and grows with large ones. */
    public static float scale(Window w) {
        return Math.max(0.8f, Math.min(w.getWidth() / 1280f, w.getHeight() / 720f));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        Window w = minecraft.getWindow();
        float scale = scale(w);
        float px = (float) (minecraft.mouseHandler.xpos() * w.getWidth() / Math.max(1, w.getScreenWidth()));
        float py = (float) (minecraft.mouseHandler.ypos() * w.getHeight() / Math.max(1, w.getScreenHeight()));
        ui.mouse(px / scale, py / scale);
        ui.begin(w.getWidth(), w.getHeight(), scale);
        draw(ui);
        ui.end();
        Toasts.render(ui.c, ui.width());
        if (ui.wantsHand()) {
            g.requestCursor(CursorTypes.POINTING_HAND);
        }
        GuiBatch.submit(g, ui.c, w.getGuiScale());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        // The interface brings its own background.
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubled) {
        if (e.button() <= 1) {
            ui.button(e.button() == 1, true);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        if (e.button() <= 1) {
            ui.button(e.button() == 1, false);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        ui.wheel((float) vertical);
        return true;
    }

    /** Whether a key closes the screen when no control needs it. */
    protected boolean closes(KeyEvent e) {
        return e.isEscape();
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (!ui.isTyping() && !ui.hasOverlay() && closes(e)) {
            onClose();
        } else {
            ui.key(e);
        }
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        if (e.isAllowedChatCharacter()) {
            ui.type(e.codepointAsString());
        }
        return true;
    }

    @Override
    public void onClose() {
        ui.closeOverlays();
        Minecraft.getInstance().setScreen(null);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
