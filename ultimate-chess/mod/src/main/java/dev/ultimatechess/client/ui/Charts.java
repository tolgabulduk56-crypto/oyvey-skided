package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.core.analysis.GameReport;
import dev.ultimatechess.core.analysis.MoveClass;
import dev.ultimatechess.core.analysis.MoveReview;
import dev.ultimatechess.core.analysis.WinProbability;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Position;
import java.util.List;
import java.util.function.DoubleFunction;
import java.util.function.IntFunction;

/** Graphs of the interface. Every graph shows its values when the pointer is over it. */
public final class Charts {
    private static final int GRID = 0xFF2C313C;
    public static final int WIN = Theme.GREEN;
    public static final int DRAW = 0xFF8A92A3;
    public static final int LOSS = Theme.RED;

    /** One row of a bar chart. */
    public record Bar(String label, double value, String text, String tip) {
    }

    private Charts() {
    }

    /** White's winning chances during a game. @return the ply that was clicked, or -1 */
    public static int evaluation(Ui ui, Rect r, ChessGame game, GameReport report, int ply) {
        Canvas c = ui.c;
        int n = report.evaluations().size();
        c.round(r.x(), r.y(), r.w(), r.h(), 6, 0xFF383B44);
        if (n < 2) {
            return -1;
        }
        Rect p = r.inset(0, 3);
        float step = p.w() / (n - 1);
        c.pushClip(r.x(), r.y(), r.w(), r.h());
        for (int i = 0; i + 1 < n; i++) {
            c.area(p.x() + i * step, y(p, report.whiteWin(i)), p.x() + (i + 1) * step, y(p, report.whiteWin(i + 1)), r.bottom(), 0xFFDCD8CE, 0xFFC9C5BA);
        }
        c.rect(r.x(), p.cy() - 0.5f, r.w(), 1, 0x80808590);
        for (int i = 0; i + 1 < n; i++) {
            c.line(p.x() + i * step, y(p, report.whiteWin(i)), p.x() + (i + 1) * step, y(p, report.whiteWin(i + 1)), 2, 0xFF9A9486);
        }
        c.rect(p.x() + ply * step - 0.75f, r.y(), 1.5f, r.h(), Theme.ACCENT);
        for (MoveReview m : report.moves()) {
            MoveClass t = m.type();
            if (t.isSerious() || t == MoveClass.MISS || t == MoveClass.BRILLIANT || t == MoveClass.GREAT) {
                dot(c, p.x() + (m.ply() + 1) * step, y(p, report.whiteWin(m.ply() + 1)), t.color());
            }
        }
        c.ring(p.x() + ply * step, y(p, report.whiteWin(ply)), 6, 2, Theme.ACCENT);
        int clicked = -1;
        if (ui.hover(r)) {
            int at = Math.max(0, Math.min(n - 1, Math.round((ui.mx() - p.x()) / step)));
            c.rect(p.x() + at * step - 0.5f, r.y(), 1, r.h(), 0xC0FFFFFF);
            StringBuilder b = new StringBuilder();
            if (at > 0 && at <= report.moves().size()) {
                MoveReview m = report.moves().get(at - 1);
                Position start = game.positionAt(0);
                b.append(MoveReview.numbering(m.ply(), start.fullmoveNumber(), start.sideToMove() == Position.WHITE)).append(' ').append(m.san()).append(" · ").append(m.type().label()).append('\n');
            } else {
                b.append("Start\n");
            }
            b.append(WinProbability.verdict(report.whiteWin(at))).append(" (").append(report.evaluations().get(at).format()).append(')');
            ui.readout(b.toString());
            if (ui.click("evaluation graph", r)) {
                clicked = at;
            }
        }
        c.popClip();
        return clicked;
    }

    private static float y(Rect p, double win) {
        return p.y() + (float) (1 - win) * p.h();
    }

    /** Marker with a ring in the surface color, so that it stays visible on top of a line. */
    private static void dot(Canvas c, float x, float y, int color) {
        c.circle(x, y, 6, Theme.SURFACE);
        c.circle(x, y, 4.2f, color);
    }

    /**
     * A single value over time.
     *
     * @param minSpan smallest range of the vertical axis, so that small changes do not look dramatic
     * @param tip     text for a point below the pointer
     */
    public static void line(Ui ui, Rect r, double[] values, double minSpan, double floor, double ceiling, DoubleFunction<String> format, IntFunction<String> tip,
                            String from, String to) {
        Canvas c = ui.c;
        if (values.length == 0) {
            return;
        }
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        for (double v : values) {
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        double grow = Math.max(0, minSpan - (max - min)) / 2;
        min = Math.max(floor, min - grow);
        max = Math.min(ceiling, max + grow);
        if (max - min < 1e-9) {
            max = min + 1;
        }
        double unit = niceStep((max - min) / 3);
        min = Math.floor(min / unit) * unit;
        max = Math.min(Math.max(ceiling, max), Math.ceil(max / unit) * unit);
        float gutter = 44;
        Rect p = new Rect(r.x() + gutter, r.y() + 6, r.w() - gutter - 46, r.h() - 28);
        for (double t = min; t <= max + unit * 0.01; t += unit) {
            float y = p.bottom() - (float) ((t - min) / (max - min)) * p.h();
            c.separator(p.x(), y, p.w(), GRID);
            c.label(format.apply(t), r.x(), y - 8, gutter - 8, 16, TextStyle.SMALL, Theme.FAINT, Align.RIGHT);
        }
        c.label(from, p.x(), p.bottom() + 5, p.w() / 2, 16, TextStyle.SMALL, Theme.FAINT, Align.LEFT);
        c.label(to, p.x() + p.w() / 2, p.bottom() + 5, p.w() / 2, 16, TextStyle.SMALL, Theme.FAINT, Align.RIGHT);
        int n = values.length;
        float step = n == 1 ? 0 : p.w() / (n - 1);
        float[] ys = new float[n];
        for (int i = 0; i < n; i++) {
            ys[i] = p.bottom() - (float) ((values[i] - min) / (max - min)) * p.h();
        }
        for (int i = 0; i + 1 < n; i++) {
            c.area(p.x() + i * step, ys[i], p.x() + (i + 1) * step, ys[i + 1], p.bottom(), Colors.alpha(Theme.ACCENT, 0.12f), Colors.alpha(Theme.ACCENT, 0.05f));
        }
        for (int i = 0; i + 1 < n; i++) {
            c.line(p.x() + i * step, ys[i], p.x() + (i + 1) * step, ys[i + 1], 2, Theme.ACCENT);
            c.circle(p.x() + i * step, ys[i], 1, Theme.ACCENT);
        }
        dot(c, p.x() + (n - 1) * step, ys[n - 1], Theme.ACCENT);
        c.textCentered(format.apply(values[n - 1]), p.x() + (n - 1) * step + 10, ys[n - 1], TextStyle.SMALL_STRONG, Theme.TEXT);
        Rect hit = new Rect(p.x() - 8, r.y(), p.w() + 16, r.h());
        if (ui.hover(hit)) {
            int at = n == 1 ? 0 : Math.max(0, Math.min(n - 1, Math.round((ui.mx() - p.x()) / step)));
            c.rect(p.x() + at * step - 0.5f, p.y(), 1, p.h(), Theme.FAINT);
            dot(c, p.x() + at * step, ys[at], Theme.ACCENT);
            ui.readout(tip.apply(at));
        }
    }

    /** 1, 2 or 5 times a power of ten that is at least the given size. */
    private static double niceStep(double raw) {
        double p = Math.pow(10, Math.floor(Math.log10(raw)));
        for (double k : new double[]{1, 2, 5, 10}) {
            if (k * p >= raw * 0.999) {
                return k * p;
            }
        }
        return 10 * p;
    }

    /** Wins, draws and losses as one divided bar with a legend below; needs a height of 50. */
    public static void results(Ui ui, Rect r, int wins, int draws, int losses) {
        results(ui, r, wins, draws, losses, WIN, DRAW, LOSS, "Won", "Drawn", "Lost");
    }

    /** Results from the pieces' point of view, for openings. */
    public static void colors(Ui ui, Rect r, int white, int draws, int black) {
        results(ui, r, white, draws, black, 0xFFE9E5DB, DRAW, 0xFF4A4038, "White wins", "Draws", "Black wins");
    }

    private static void results(Ui ui, Rect r, int a, int b, int c0, int ca, int cb, int cc, String la, String lb, String lc) {
        Canvas c = ui.c;
        int total = a + b + c0;
        int[] counts = {a, b, c0};
        int[] colors = {ca, cb, cc};
        String[] names = {la, lb, lc};
        Rect bar = r.top(24);
        if (total == 0) {
            c.round(bar.x(), bar.y(), bar.w(), bar.h(), 4, 0xFF16181E);
        }
        int parts = (a > 0 ? 1 : 0) + (b > 0 ? 1 : 0) + (c0 > 0 ? 1 : 0);
        float room = bar.w() - 2 * Math.max(0, parts - 1);
        float x = bar.x();
        for (int i = 0; i < 3; i++) {
            if (counts[i] == 0) {
                continue;
            }
            Rect part = new Rect(x, bar.y(), room * counts[i] / total, bar.h());
            c.round(part.x(), part.y(), part.w(), part.h(), 4, colors[i]);
            String text = Math.round(100f * counts[i] / total) + " %";
            if (c.width(text, TextStyle.SMALL_STRONG) + 14 < part.w()) {
                c.textCentered(text, part.x() + 7, part.cy(), TextStyle.SMALL_STRONG, Colors.luminance(colors[i]) > 0.45f ? 0xFF16181E : 0xFFFFFFFF);
            }
            if (ui.hover(part)) {
                ui.readout(names[i] + ": " + counts[i] + " of " + total + " (" + text + ")");
            }
            x += part.w() + 2;
        }
        x = r.x();
        for (int i = 0; i < 3 && r.h() > 40; i++) {
            c.circle(x + 5, r.y() + 37, 4, colors[i]);
            String text = names[i] + " " + counts[i];
            c.textCentered(text, x + 14, r.y() + 37, TextStyle.SMALL, Theme.MUTED);
            x += c.width(text, TextStyle.SMALL) + 32;
        }
    }

    /** Horizontal bars that all start at the same line. Each row needs 26 units. */
    public static void bars(Ui ui, Rect r, List<Bar> rows, double max, float labelWidth) {
        Canvas c = ui.c;
        for (int i = 0; i < rows.size(); i++) {
            Bar b = rows.get(i);
            Rect row = new Rect(r.x(), r.y() + i * 26, r.w(), 26);
            c.label(b.label(), row.x(), row.y(), labelWidth - 10, row.h(), TextStyle.SMALL, Theme.TEXT, Align.LEFT);
            float room = row.w() - labelWidth - 54;
            float w = (float) (Math.max(0, Math.min(1, b.value() / max)) * room);
            c.rect(row.x() + labelWidth, row.y() + 7, Math.min(w, 4), 12, Theme.ACCENT);
            c.round(row.x() + labelWidth, row.y() + 7, Math.max(4, w), 12, 4, Theme.ACCENT);
            c.textCentered(b.text(), row.x() + labelWidth + Math.max(4, w) + 7, row.cy(), TextStyle.SMALL_STRONG, Theme.MUTED);
            if (b.tip() != null && ui.hover(row)) {
                ui.readout(b.tip());
            }
        }
    }

    /** A single number with its name. */
    public static void tile(Ui ui, Rect r, String label, String value, String note) {
        Canvas c = ui.c;
        c.round(r.x(), r.y(), r.w(), r.h(), 8, 0xFF16181E);
        c.label(label, r.x() + 12, r.y() + 8, r.w() - 20, 16, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        c.label(value, r.x() + 12, r.y() + 24, r.w() - 20, 28, TextStyle.TITLE, Theme.TEXT, Align.LEFT);
        if (note != null && r.h() > 66) {
            c.label(note, r.x() + 12, r.y() + 52, r.w() - 20, 16, TextStyle.SMALL, Theme.FAINT, Align.LEFT);
        }
    }
}
