package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.Settings;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.Font;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.core.analysis.MoveClass;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.Squares;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Two-dimensional board with animated pieces, drag and drop, click moves and drawn arrows. */
public final class BoardView {
    public record Arrow(int from, int to, int color) {
    }

    /** What to show besides the pieces; filled anew every frame. */
    public static final class Options {
        public int lastMove = Move.NONE;
        public boolean white;
        public boolean black;
        public final List<Arrow> arrows = new ArrayList<>();
        public MoveClass badge;
        public int badgeSquare = -1;
        /** Square with a pulsing frame, or -1. */
        public int hint = -1;
        public int hintColor = Theme.ACCENT;

        public Options last(int move) {
            lastMove = move;
            return this;
        }

        public Options movable(boolean w, boolean b) {
            white = w;
            black = b;
            return this;
        }

        public Options arrow(int move, int color) {
            if (move != Move.NONE) {
                arrows.add(new Arrow(Move.from(move), Move.to(move), color));
            }
            return this;
        }
    }

    private record Slide(int piece, int from, int to, double start) {
    }

    public static final int BEST_ARROW = 0xD86FB857;
    public static final int IDEA_ARROW = 0xC05B9BD5;
    public static final int THREAT_ARROW = 0xC8E0605A;
    private static final int DRAWN = 0xD0E58F45;

    public boolean flipped;
    private int selected = -1;
    private boolean dragging;
    private boolean unselect;
    private float grabX;
    private float grabY;
    private int promotionFrom = -1;
    private int promotionTo;
    private int[] shown;
    private final List<Slide> slides = new ArrayList<>();
    private int dropped = -1;
    private int arrowFrom = -1;
    private final Set<Integer> drawn = new LinkedHashSet<>();
    private float sq;
    private float x0;
    private float y0;

    public void clearDrawings() {
        drawn.clear();
    }

    public void deselect() {
        selected = -1;
        dragging = false;
        promotionFrom = -1;
    }

    private float left(int square) {
        int f = Squares.file(square);
        return x0 + (flipped ? 7 - f : f) * sq;
    }

    private float top(int square) {
        int r = Squares.rank(square);
        return y0 + (flipped ? r : 7 - r) * sq;
    }

    private int squareAt(float x, float y) {
        int f = (int) Math.floor((x - x0) / sq);
        int r = (int) Math.floor((y - y0) / sq);
        return f < 0 || r < 0 || f > 7 || r > 7 ? -1 : flipped ? Squares.of(7 - f, r) : Squares.of(f, 7 - r);
    }

    /** Side of the board in layout units when it is fitted into the given space, a multiple of 8 pixels. */
    public static float fit(Ui ui, float space) {
        float s = ui.c.scale();
        return (float) Math.floor(space * s / 8) * 8 / s;
    }

    /** Draws the board and returns the move the user made, or {@code Move.NONE}. */
    public int render(Ui ui, Rect area, Position pos, Options o) {
        Canvas c = ui.c;
        Settings set = Chess.settings();
        float size = fit(ui, Math.min(area.w(), area.h()));
        sq = size / 8;
        x0 = Math.round((area.x() + (area.w() - size) / 2) * c.scale()) / c.scale();
        y0 = Math.round((area.y() + (area.h() - size) / 2) * c.scale()) / c.scale();
        Rect board = new Rect(x0, y0, size, size);
        track(ui, pos, set);
        int move = Move.NONE;
        if (promotionFrom >= 0) {
            move = Move.NONE;
        } else {
            move = input(ui, board, pos, o, set);
        }
        c.shadow(x0, y0 + 2, size, size, 2, 10, 0x90000000);
        squares(c, set);
        highlights(ui, c, pos, o, set);
        pieces(ui, c, pos, set);
        for (int a : drawn) {
            if ((a >> 6) == (a & 63)) {
                c.ring(left(a & 63) + sq / 2, top(a & 63) + sq / 2, sq * 0.47f, sq * 0.06f, DRAWN);
            } else {
                arrow(c, a >> 6, a & 63, DRAWN);
            }
        }
        for (Arrow a : o.arrows) {
            arrow(c, a.from, a.to, a.color);
        }
        if (o.badge != null && o.badgeSquare >= 0) {
            badge(c, left(o.badgeSquare) + sq * 0.93f, top(o.badgeSquare) + sq * 0.07f, sq * 0.2f, o.badge);
        }
        if (promotionFrom >= 0) {
            move = choosePromotion(ui, pos, set);
        }
        if (move != Move.NONE) {
            selected = -1;
            dragging = false;
            drawn.clear();
        }
        return move;
    }

    /** Compares the position with the one drawn before and starts sliding pieces that moved. */
    private void track(Ui ui, Position pos, Settings set) {
        int[] now = new int[64];
        for (int s = 0; s < 64; s++) {
            now[s] = pos.at(s);
        }
        if (shown == null) {
            shown = now;
            return;
        }
        if (!java.util.Arrays.equals(shown, now)) {
            slides.clear();
            boolean[] used = new boolean[64];
            int changes = 0;
            for (int s = 0; s < 64; s++) {
                if (now[s] != 0 && now[s] != shown[s]) {
                    changes++;
                    int from = source(shown, now, used, s, now[s]);
                    if (from < 0 && Position.typeOf(now[s]) != Position.PAWN) {
                        // A promoted piece starts as a pawn, and a pawn returns when a promotion is taken back.
                        from = source(shown, now, used, s, Position.piece(Position.colorOf(now[s]), Position.PAWN));
                    }
                    if (from >= 0) {
                        used[from] = true;
                        if (s != dropped) {
                            slides.add(new Slide(now[s], from, s, ui.time()));
                        }
                    }
                }
            }
            if (changes > 4) {
                slides.clear();
            }
            dropped = -1;
            shown = now;
            selected = -1;
            dragging = false;
            promotionFrom = -1;
        }
        float duration = set.animationMillis / 1000;
        slides.removeIf(s -> ui.time() - s.start >= duration);
    }

    private static int source(int[] before, int[] now, boolean[] used, int target, int piece) {
        int best = -1;
        for (int s = 0; s < 64; s++) {
            if (before[s] == piece && now[s] != piece && !used[s] && (best < 0 || Squares.distance(s, target) < Squares.distance(best, target))) {
                best = s;
            }
        }
        return best;
    }

    private int input(Ui ui, Rect board, Position pos, Options o, Settings set) {
        int over = ui.hover(board) ? squareAt(ui.mx(), ui.my()) : -1;
        boolean mine = pos.sideToMove() == Position.WHITE ? o.white : o.black;
        if (ui.rightPressedIn(board)) {
            if (selected >= 0) {
                deselect();
            } else {
                arrowFrom = over;
            }
        }
        if (ui.rightReleased() && arrowFrom >= 0) {
            if (over >= 0) {
                int key = arrowFrom << 6 | over;
                if (!drawn.remove(key)) {
                    drawn.add(key);
                }
            }
            arrowFrom = -1;
        }
        if (!mine) {
            if (ui.pressedIn(board)) {
                drawn.clear();
            }
            selected = -1;
            dragging = false;
            return Move.NONE;
        }
        if (ui.pressedIn(board) && over >= 0) {
            drawn.clear();
            int piece = pos.at(over);
            boolean own = piece != 0 && Position.colorOf(piece) == pos.sideToMove();
            if (selected >= 0 && selected != over && !own) {
                int m = attempt(pos, selected, over, set);
                if (m != Move.NONE || promotionFrom >= 0) {
                    return m;
                }
            }
            if (own) {
                unselect = selected == over;
                selected = over;
                dragging = true;
                grabX = ui.mx();
                grabY = ui.my();
            } else {
                selected = -1;
            }
        }
        if (dragging && !ui.isDown()) {
            dragging = false;
            if (over == selected || over < 0) {
                if (unselect && over == selected) {
                    selected = -1;
                }
            } else {
                int m = attempt(pos, selected, over, set);
                if (m != Move.NONE) {
                    dropped = over;
                }
                return m;
            }
        }
        return Move.NONE;
    }

    private int attempt(Position pos, int from, int to, Settings set) {
        int found = Move.NONE;
        for (int m : pos.legalMovesFrom(from)) {
            if (Move.to(m) == to) {
                if (Move.promotion(m) == 0 || set.autoQueen && Move.promotion(m) == Position.QUEEN) {
                    return m;
                }
                found = m;
            }
        }
        if (found != Move.NONE) {
            promotionFrom = from;
            promotionTo = to;
        }
        return Move.NONE;
    }

    private void squares(Canvas c, Settings set) {
        Settings.BoardTheme t = set.theme;
        c.rect(x0, y0, sq * 8, sq * 8, t.light);
        for (int r = 0; r < 8; r++) {
            for (int f = (r + 1) % 2; f < 8; f += 2) {
                c.rect(x0 + f * sq, y0 + r * sq, sq, sq, t.dark);
            }
        }
        if (set.coordinates && sq >= 26) {
            TextStyle st = new TextStyle(Font.SEMIBOLD, Math.max(8.5f, sq * 0.17f));
            for (int i = 0; i < 8; i++) {
                int color = i % 2 == 0 ? t.dark : t.light;
                c.textCentered(String.valueOf((char) ('1' + (flipped ? i : 7 - i))), x0 + sq * 0.06f, y0 + i * sq + sq * 0.14f, st, color);
                String file = String.valueOf((char) ('a' + (flipped ? 7 - i : i)));
                c.textCentered(file, x0 + (i + 1) * sq - sq * 0.06f - c.width(file, st), y0 + 8 * sq - sq * 0.13f, st, i % 2 == 0 ? t.light : t.dark);
            }
        }
    }

    private void highlights(Ui ui, Canvas c, Position pos, Options o, Settings set) {
        if (set.highlightLast && o.lastMove != Move.NONE) {
            int color = o.badge != null ? Colors.alpha(o.badge.color(), 0.5f) : 0x80F2D24B;
            c.rect(left(Move.from(o.lastMove)), top(Move.from(o.lastMove)), sq, sq, color);
            c.rect(left(Move.to(o.lastMove)), top(Move.to(o.lastMove)), sq, sq, color);
        }
        if (pos.inCheck()) {
            int k = pos.kingSquare(pos.sideToMove());
            c.pushClip(left(k), top(k), sq, sq);
            float d = sq * 0.32f;
            c.shadow(left(k) + sq / 2 - d, top(k) + sq / 2 - d, 2 * d, 2 * d, d, sq * 0.24f, 0xFFE8362F);
            c.popClip();
        }
        if (selected >= 0) {
            c.rect(left(selected), top(selected), sq, sq, 0x806CA84F);
            if (set.legalMoves) {
                int seen = -1;
                for (int m : pos.legalMovesFrom(selected)) {
                    int to = Move.to(m);
                    if (to == seen) {
                        continue;
                    }
                    seen = to;
                    float cx = left(to) + sq / 2;
                    float cy = top(to) + sq / 2;
                    if (ui.hover(new Rect(left(to), top(to), sq, sq))) {
                        c.rect(left(to), top(to), sq, sq, 0x606CA84F);
                    }
                    if (pos.isCapture(m)) {
                        c.ring(cx, cy, sq * 0.48f, sq * 0.085f, 0x55182018);
                    } else {
                        c.circle(cx, cy, sq * 0.155f, 0x55182018);
                    }
                }
            }
        }
        if (o.hint >= 0) {
            float p = 0.55f + 0.35f * (float) Math.sin(ui.time() * 5);
            c.border(left(o.hint), top(o.hint), sq, sq, 3, sq * 0.07f, Colors.alpha(o.hintColor, p));
            c.rect(left(o.hint), top(o.hint), sq, sq, Colors.alpha(o.hintColor, 0.22f));
        }
    }

    private void pieces(Ui ui, Canvas c, Position pos, Settings set) {
        boolean moved = dragging && Math.hypot(ui.mx() - grabX, ui.my() - grabY) > 3;
        for (int s = 0; s < 64; s++) {
            int p = pos.at(s);
            if (p == 0 || isSliding(s) || promotionFrom == s) {
                continue;
            }
            c.piece(set.pieceArt, p, left(s), top(s), sq, moved && s == selected ? 0.35f : 1);
        }
        float duration = Math.max(0.001f, set.animationMillis / 1000);
        for (Slide s : slides) {
            float t = (float) Math.min(1, (ui.time() - s.start) / duration);
            t = t * t * (3 - 2 * t);
            c.piece(set.pieceArt, s.piece, left(s.from) + (left(s.to) - left(s.from)) * t, top(s.from) + (top(s.to) - top(s.from)) * t, sq, 1);
        }
        if (moved && selected >= 0 && pos.at(selected) != 0) {
            float big = sq * 1.12f;
            c.piece(set.pieceArt, pos.at(selected), ui.mx() - big / 2, ui.my() - big / 2, big, 1);
        }
    }

    private boolean isSliding(int square) {
        for (Slide s : slides) {
            if (s.to == square) {
                return true;
            }
        }
        return false;
    }

    private void arrow(Canvas c, int from, int to, int color) {
        float ax = left(from) + sq / 2;
        float ay = top(from) + sq / 2;
        float bx = left(to) + sq / 2;
        float by = top(to) + sq / 2;
        float len = (float) Math.hypot(bx - ax, by - ay);
        float ux = (bx - ax) / len;
        float uy = (by - ay) / len;
        c.arrow(ax + ux * sq * 0.3f, ay + uy * sq * 0.3f, bx + ux * sq * 0.05f, by + uy * sq * 0.05f, sq * 0.17f, color);
    }

    /** Round sign of a move classification. */
    public static void badge(Canvas c, float cx, float cy, float r, MoveClass type) {
        c.circle(cx, cy + r * 0.12f, r, 0x60000000);
        c.circle(cx, cy, r, type.color());
        String icon = icon(type);
        if (icon != null) {
            c.icon(icon, cx, cy, r * 1.35f, 0xFFFFFFFF);
        } else {
            TextStyle st = new TextStyle(Font.BOLD, r * 1.25f);
            c.textCentered(type.symbol(), cx - c.width(type.symbol(), st) / 2, cy, st, 0xFFFFFFFF);
        }
    }

    private static String icon(MoveClass type) {
        return switch (type) {
            case BEST -> "star";
            case EXCELLENT, GOOD -> "check";
            case BOOK -> "book-open";
            case MISS -> "x";
            default -> null;
        };
    }

    private int choosePromotion(Ui ui, Position pos, Settings set) {
        Canvas c = ui.c;
        c.rect(x0, y0, sq * 8, sq * 8, 0x70000000);
        int[] types = {Position.QUEEN, Position.KNIGHT, Position.ROOK, Position.BISHOP};
        boolean topEdge = top(promotionTo) < y0 + sq * 4;
        float x = left(promotionTo);
        float y = topEdge ? top(promotionTo) : top(promotionTo) - 3 * sq;
        c.shadow(x, y + 3, sq, 4 * sq, 5, 12, 0xC0000000);
        c.round(x, y, sq, 4 * sq, 5, 0xFFF4F1EA);
        for (int i = 0; i < 4; i++) {
            Rect r = new Rect(x, topEdge ? y + i * sq : y + (3 - i) * sq, sq, sq);
            if (ui.hover(r)) {
                c.round(r.x(), r.y(), sq, sq, 5, 0xFFE3B565);
            }
            c.piece(set.pieceArt, Position.piece(pos.sideToMove(), types[i]), r.x() + sq * 0.05f, r.y() + sq * 0.05f, sq * 0.9f, 1);
            if (ui.click("promotion" + i, r)) {
                int move = Move.of(promotionFrom, promotionTo, types[i]);
                promotionFrom = -1;
                dropped = promotionTo;
                return pos.isLegal(move) ? move : Move.NONE;
            }
        }
        if (ui.pressedIn(new Rect(0, 0, ui.width(), ui.height())) && !new Rect(x, y, sq, 4 * sq).contains(ui.mx(), ui.my())) {
            promotionFrom = -1;
            selected = -1;
        }
        return Move.NONE;
    }

    /** Small, still board for lists and cards. */
    public static void thumbnail(Ui ui, Rect area, Position pos, boolean flipped, int lastMove) {
        Canvas c = ui.c;
        Settings set = Chess.settings();
        float s = fit(ui, Math.min(area.w(), area.h())) / 8;
        float x = Math.round((area.x() + (area.w() - s * 8) / 2) * c.scale()) / c.scale();
        float y = Math.round((area.y() + (area.h() - s * 8) / 2) * c.scale()) / c.scale();
        c.rect(x, y, s * 8, s * 8, set.theme.light);
        for (int i = 0; i < 64; i++) {
            int f = flipped ? 7 - Squares.file(i) : Squares.file(i);
            int r = flipped ? Squares.rank(i) : 7 - Squares.rank(i);
            if ((f + r) % 2 == 1) {
                c.rect(x + f * s, y + r * s, s, s, set.theme.dark);
            }
            if (lastMove != Move.NONE && (Move.from(lastMove) == i || Move.to(lastMove) == i)) {
                c.rect(x + f * s, y + r * s, s, s, 0x80F2D24B);
            }
            if (pos.at(i) != 0) {
                c.piece(set.pieceArt, pos.at(i), x + f * s, y + r * s, s, 1);
            }
        }
    }

    /** Vertical bar that shows who is ahead. */
    public static void evaluationBar(Ui ui, Rect r, Double whiteWin, String text, boolean flipped) {
        Canvas c = ui.c;
        float target = whiteWin == null ? 0.5f : (float) (double) whiteWin;
        float v = ui.follow("evaluation" + Math.round(r.x()), target, 7, 0.5f);
        float white = r.h() * v;
        c.round(r.x(), r.y(), r.w(), r.h(), 4, 0xFF3B3E46);
        c.pushClip(r.x(), flipped ? r.y() : r.bottom() - white, r.w(), white);
        c.round(r.x(), r.y(), r.w(), r.h(), 4, 0xFFF1EFEA);
        c.popClip();
        if (text != null) {
            TextStyle st = new TextStyle(Font.SEMIBOLD, 9.5f);
            boolean atWhite = target >= 0.5f;
            boolean bottom = atWhite != flipped;
            c.label(text, r.x() - 6, bottom ? r.bottom() - 17 : r.y() + 3, r.w() + 12, 14, st, atWhite ? 0xFF2A2C31 : 0xFFE9E7E2, Align.CENTER);
        }
    }
}
