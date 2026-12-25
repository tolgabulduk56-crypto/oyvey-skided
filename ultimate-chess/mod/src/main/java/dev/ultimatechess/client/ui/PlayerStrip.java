package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.BoardSource;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.Font;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.core.chess.ChessClock;
import dev.ultimatechess.core.chess.Position;

/** Name, rating, captured pieces and clock of one player, shown above or below a board. */
public final class PlayerStrip {
    private static final int[] VALUES = {0, 1, 3, 3, 5, 9, 0};
    private static final int[] FULL = {0, 8, 2, 2, 2, 1, 1};
    private static final TextStyle CLOCK = new TextStyle(Font.BOLD, 17);

    private PlayerStrip() {
    }

    public static void render(Ui ui, Rect r, BoardSource s, int side) {
        Canvas c = ui.c;
        boolean running = s.running() == side;
        float x = r.x();
        c.round(x, r.cy() - 14, 28, 28, 7, side == Position.WHITE ? 0xFFEDE8DC : 0xFF3A3632);
        c.piece(Chess.settings().pieceArt, Position.piece(side, Position.KING), x + 3, r.cy() - 11, 22, 1);
        x += 38;
        String name = c.ellipsize(s.name(side), TextStyle.STRONG, r.w() - 170);
        c.textCentered(name, x, r.cy() - 7.5f, TextStyle.STRONG, Theme.TEXT);
        String detail = s.detail(side);
        if (!detail.isEmpty()) {
            c.textCentered("(" + detail + ")", x + c.width(name, TextStyle.STRONG) + 6, r.cy() - 7.5f, TextStyle.SMALL, Theme.MUTED);
        }
        captured(c, s.position(), side, x - 2, r.cy() + 8.5f);
        long left = s.clock(side);
        if (left >= 0) {
            Rect box = new Rect(r.right() - 92, r.cy() - 16, 92, 32);
            boolean low = left < 20_000 && running;
            c.round(box.x(), box.y(), box.w(), box.h(), 7, low ? 0xFF7A2E2B : running ? 0xFFF0ECE2 : Theme.RAISED);
            if (running) {
                float phase = left % 1000 / 1000f;
                c.icon("clock", box.x() + 15, box.cy(), 13, low ? 0xFFFFD9D6 : Colors.alpha(0xFF2B2822, 0.45f + 0.55f * phase));
            }
            c.label(ChessClock.format(left), box.x(), box.y(), box.w() - 11, box.h(), CLOCK, low ? 0xFFFFFFFF : running ? 0xFF1F1C17 : Theme.MUTED, Align.RIGHT);
        }
    }

    /** Pieces this side has taken, and by how much it is ahead. */
    static void captured(Canvas c, Position p, int side, float x, float cy) {
        int lead = 0;
        for (int type = Position.PAWN; type <= Position.QUEEN; type++) {
            int own = p.count(side, type);
            int theirs = p.count(side ^ 1, type);
            lead += (own - theirs) * VALUES[type];
            int missing = Math.max(0, FULL[type] - theirs);
            for (int i = 0; i < missing; i++) {
                c.piece(Chess.settings().pieceArt, Position.piece(side ^ 1, type), x, cy - 8, 16, 0.95f);
                x += type == Position.PAWN ? 7 : 9;
            }
            if (missing > 0) {
                x += 5;
            }
        }
        if (lead > 0) {
            c.textCentered("+" + lead, x + 4, cy, TextStyle.SMALL_STRONG, Theme.MUTED);
        }
    }
}
