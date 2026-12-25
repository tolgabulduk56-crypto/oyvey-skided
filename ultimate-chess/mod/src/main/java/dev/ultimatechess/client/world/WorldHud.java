package dev.ultimatechess.client.world;

import com.mojang.blaze3d.platform.Window;
import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.Keys;
import dev.ultimatechess.client.game.BoardSource;
import dev.ultimatechess.client.game.GameSession;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.GuiBatch;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.ui.PlayerStrip;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Toasts;
import dev.ultimatechess.client.ui.UiScreen;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.core.chess.Position;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** Information over the normal game view: hints, toasts and the clocks of a seated player. */
public final class WorldHud {
    private final Ui ui = new Ui();

    public void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen instanceof UiScreen) {
            return;
        }
        Boards boards = Chess.boards();
        String hint = boards.hint();
        boolean placing = boards.placement().isActive();
        boolean seated = boards.seat().isSeated();
        if (!placing && !seated && hint == null && Toasts.isEmpty()) {
            return;
        }
        Window w = mc.getWindow();
        float scale = UiScreen.scale(w);
        ui.begin(w.getWidth(), w.getHeight(), scale);
        Canvas c = ui.c;
        float mid = ui.width() / 2;
        if (placing) {
            String size = String.format(java.util.Locale.ROOT, "%.1f blocks", boards.placement().size());
            keys(mid, ui.height() - 118, "Right click", "place", "Scroll", "turn", "Sprint + scroll", "resize (" + size + ")", "Sneak", "free position", "Left click", "cancel");
        } else if (seated) {
            seated(boards.seat().board(), boards.seat().side());
            keys(mid, ui.height() - 96, "Click", "select and move", Keys.MENU.getTranslatedKeyMessage().getString(), "menu", "Move", "stand up");
        } else if (hint != null) {
            float tw = c.width(hint, TextStyle.SMALL_STRONG) + 44;
            c.round(mid - tw / 2, ui.height() / 2 + 20, tw, 24, 12, 0xC0101216);
            c.icon("armchair", mid - tw / 2 + 17, ui.height() / 2 + 32, 13, Theme.ACCENT);
            c.textCentered(hint, mid - tw / 2 + 30, ui.height() / 2 + 32, TextStyle.SMALL_STRONG, Theme.TEXT);
        }
        ui.end();
        Toasts.render(c, ui.width());
        GuiBatch.submit(g, c, w.getGuiScale());
    }

    private void seated(WorldBoard b, int side) {
        BoardSource s = b.source();
        if (s == null) {
            return;
        }
        float w = 330;
        Rect r = new Rect(14, 14, w, 124);
        Canvas c = ui.c;
        c.round(r.x(), r.y(), r.w(), r.h(), 12, 0xD0171A20);
        Rect in = r.inset(12, 8);
        PlayerStrip.render(ui, in.top(40), s, side ^ 1);
        PlayerStrip.render(ui, in.below(42).top(40), s, side);
        boolean over = s.game().isOver();
        c.label(s.status(), in.x(), in.bottom() - 22, in.w(), 22, TextStyle.SMALL_STRONG, over ? Theme.ACCENT : s.controls(s.position().sideToMove()) ? Theme.GREEN : Theme.MUTED, Align.LEFT);
        if (s instanceof GameSession g && g.hasDrawOffer()) {
            c.label("Draw offered · " + Keys.MENU.getTranslatedKeyMessage().getString() + " to answer", in.x(), in.bottom() - 22, in.w(), 22, TextStyle.SMALL, Theme.ACCENT, Align.RIGHT);
        } else if (s instanceof GameSession g && g.notice() != null) {
            c.label(g.notice(), in.x(), in.bottom() - 22, in.w(), 22, TextStyle.SMALL, Theme.ACCENT, Align.RIGHT);
        } else if (s.game().size() > 0) {
            int n = s.game().size();
            String last = (n + 1) / 2 + (n % 2 == 1 ? ". " : "… ") + s.game().plies().get(n - 1).san();
            c.label(last, in.x(), in.bottom() - 22, in.w(), 22, TextStyle.SMALL_STRONG, Theme.TEXT, Align.RIGHT);
        }
        if (s.position().inCheck() && !over && s.controls(s.position().sideToMove())) {
            String text = "Check!";
            float tw = c.width(text, TextStyle.HEADING) + 32;
            c.round(ui.width() / 2 - tw / 2, 20, tw, 34, 17, 0xE0922D28);
            c.label(text, ui.width() / 2 - tw / 2, 20, tw, 34, TextStyle.HEADING, 0xFFFFFFFF, Align.CENTER);
        }
        if (s.position().sideToMove() == Position.WHITE && s.game().size() == 0 && s.controls(Position.WHITE)) {
            c.label("White begins", in.x(), in.bottom() - 22, in.w(), 22, TextStyle.SMALL, Theme.MUTED, Align.RIGHT);
        }
    }

    /** Row of key names with explanations. */
    private void keys(float mid, float y, String... parts) {
        Canvas c = ui.c;
        float total = 16;
        for (int i = 0; i < parts.length; i++) {
            total += c.width(parts[i], i % 2 == 0 ? TextStyle.SMALL_STRONG : TextStyle.SMALL) + (i % 2 == 0 ? 20 : 18);
        }
        float x = mid - total / 2;
        c.round(x, y, total, 32, 10, 0xC8101216);
        x += 14;
        for (int i = 0; i < parts.length; i++) {
            boolean key = i % 2 == 0;
            TextStyle st = key ? TextStyle.SMALL_STRONG : TextStyle.SMALL;
            float w = c.width(parts[i], st);
            if (key) {
                c.round(x - 4, y + 7, w + 10, 18, 5, 0xFF39404D);
                c.textCentered(parts[i], x + 1, y + 16, st, Theme.ACCENT);
                x += w + 14;
            } else {
                c.textCentered(parts[i], x, y + 16, st, Theme.TEXT);
                x += w + 20;
            }
        }
    }
}
