package dev.ultimatechess.client.world;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.client.ui.UiScreen;
import dev.ultimatechess.core.chess.Position;
import java.util.function.IntConsumer;

/** Small dialog that asks which piece a pawn becomes when playing on a board in the world. */
final class PromotionScreen extends UiScreen {
    private static final int[] TYPES = {Position.QUEEN, Position.KNIGHT, Position.ROOK, Position.BISHOP};
    private static final String[] NAMES = {"Queen", "Knight", "Rook", "Bishop"};
    private final int side;
    private final IntConsumer onChoice;

    PromotionScreen(int side, IntConsumer onChoice) {
        super("Promotion");
        this.side = side;
        this.onChoice = onChoice;
    }

    @Override
    protected void draw(Ui ui) {
        Rect r = new Rect(0, 0, ui.width(), ui.height()).center(440, 158);
        ui.c.shadow(r.x(), r.y() + 4, r.w(), r.h(), 14, 20, 0xA0000000);
        ui.c.round(r.x(), r.y(), r.w(), r.h(), 14, 0xF01D2027);
        ui.c.label("Promote to", r.x(), r.y() + 10, r.w(), 24, TextStyle.HEADING, Theme.TEXT, Align.CENTER);
        for (int i = 0; i < 4; i++) {
            Rect b = r.inset(16, 0).below(42).top(100).column(i, 4, 10);
            if (ui.card(b, false, "promote" + i)) {
                onClose();
                onChoice.accept(TYPES[i]);
            }
            ui.c.piece(Chess.settings().pieceArt, Position.piece(side, TYPES[i]), b.cx() - 32, b.y() + 6, 64, 1);
            ui.c.label(NAMES[i], b.x(), b.y() + 74, b.w(), 20, TextStyle.SMALL, Theme.MUTED, Align.CENTER);
        }
    }
}
