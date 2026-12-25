package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.core.analysis.GameReport;
import dev.ultimatechess.core.analysis.MoveClass;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Position;

/** Two-column list of the moves of a game. */
public final class MoveList {
    private static final float ROW = 25;
    private final Ui.Scroll scroll = new Ui.Scroll();
    private int lastPly = -1;

    /** @return the ply that was clicked (1 is the position after the first move), or -1 */
    public int render(Ui ui, Rect r, ChessGame game, int ply, GameReport report) {
        Canvas c = ui.c;
        boolean blackFirst = game.positionAt(0).sideToMove() == Position.BLACK;
        int first = game.positionAt(0).fullmoveNumber();
        int offset = blackFirst ? 1 : 0;
        int rows = (game.size() + offset + 1) / 2;
        if (ply != lastPly) {
            lastPly = ply;
            int row = Math.max(0, (ply - 1 + offset) / 2);
            scroll.reveal((row - 1) * ROW, (row + 2) * ROW, r.h());
        }
        int clicked = -1;
        ui.beginScroll(scroll, r, rows * ROW);
        float number = 34;
        float w = (r.w() - number - 12) / 2;
        for (int row = 0; row < rows; row++) {
            float y = r.y() + row * ROW;
            if (!c.isVisible(r.x(), y, r.w(), ROW)) {
                continue;
            }
            if (row % 2 == 1) {
                c.rect(r.x(), y, r.w(), ROW, 0x0CFFFFFF);
            }
            c.label(String.valueOf(first + row), r.x(), y, number - 8, ROW, TextStyle.SMALL, Theme.FAINT, Align.RIGHT);
            for (int k = 0; k < 2; k++) {
                int i = row * 2 + k - offset;
                if (i < 0 || i >= game.size()) {
                    continue;
                }
                Rect cell = new Rect(r.x() + number + k * w, y + 1, w - 4, ROW - 2);
                boolean here = i + 1 == ply;
                if (here || ui.hover(cell)) {
                    c.round(cell.x(), cell.y(), cell.w(), cell.h(), 5, here ? Theme.HOVER : Theme.RAISED);
                }
                MoveClass type = report != null && i < report.moves().size() ? report.moves().get(i).type() : null;
                float x = cell.x() + 7;
                if (type != null) {
                    if (type.isError() || type == MoveClass.BRILLIANT || type == MoveClass.GREAT || type == MoveClass.BOOK || type == MoveClass.BEST) {
                        BoardView.badge(c, x + 6, cell.cy(), 6.5f, type);
                    } else {
                        c.circle(x + 6, cell.cy(), 2.5f, Colors.alpha(type.color(), 0.9f));
                    }
                    x += 18;
                }
                c.textCentered(game.plies().get(i).san(), x, cell.cy(), here ? TextStyle.STRONG : TextStyle.BODY,
                        type != null && type.isError() ? Colors.mix(type.color(), Theme.TEXT, 0.35f) : here ? Theme.TEXT : Colors.mix(Theme.MUTED, Theme.TEXT, 0.6f));
                if (ui.click("move" + i, cell)) {
                    clicked = i + 1;
                }
            }
        }
        ui.endScroll(scroll, r);
        return clicked;
    }
}
