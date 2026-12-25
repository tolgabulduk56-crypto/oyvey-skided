package dev.ultimatechess.client.gfx;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Drawing surface of the interface. Coordinates are layout units that are multiplied by
 * {@link #scale()}; edges are snapped to whole pixels. The result is a list of quads which can be
 * shown on the screen ({@link GuiBatch}) or on a panel in the world.
 */
public final class Canvas {
    private record Corner(int radius, int border) {
    }

    private record Shadow(int radius, int blur) {
    }

    private record IconKey(String name, int size) {
    }

    private record WrapKey(String text, TextStyle style, int width) {
    }

    private static final Map<WrapKey, List<String>> WRAPS = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<WrapKey, List<String>> eldest) {
            return size() > 600;
        }
    };

    private QuadBuffer quads = new QuadBuffer();
    private QuadBuffer spare = new QuadBuffer();
    private float scale = 1;
    private float alpha = 1;
    private float dx;
    private float dy;
    private float clipX0;
    private float clipY0;
    private float clipX1;
    private float clipY1;
    private final Deque<float[]> clips = new ArrayDeque<>();
    private final List<Placed> pictures = new ArrayList<>();

    /** Starts a new picture of the given size in pixels. The previous one stays valid until the next call. */
    public void begin(float scale, float width, float height) {
        QuadBuffer q = quads;
        quads = spare;
        spare = q;
        quads.clear();
        this.scale = scale;
        alpha = 1;
        dx = dy = 0;
        clips.clear();
        pictures.clear();
        clipX0 = clipY0 = 0;
        clipX1 = width;
        clipY1 = height;
    }

    public QuadBuffer quads() {
        return quads;
    }

    /** A picture, its area in pixels and the number of vertices that lie below it. */
    record Placed(Picture picture, int vertices, float x0, float y0, float x1, float y1) {
    }

    List<Placed> pictures() {
        return pictures;
    }

    /** Places a picture above everything drawn so far. Pictures cannot be clipped or faded. */
    public void picture(float x, float y, float w, float h, Picture p) {
        if (alpha > 0.99f) {
            pictures.add(new Placed(p, quads.vertices(), px(x), py(y), px(x + w), py(y + h)));
        }
    }

    /** Pixels per layout unit. */
    public float scale() {
        return scale;
    }

    public float alpha() {
        return alpha;
    }

    public void alpha(float a) {
        alpha = a;
    }

    /** Shifts everything drawn afterwards; returns nothing to restore, so call it again with the negative offset. */
    public void translate(float x, float y) {
        dx += x;
        dy += y;
    }

    public void pushClip(float x, float y, float w, float h) {
        clips.push(new float[]{clipX0, clipY0, clipX1, clipY1});
        clipX0 = Math.max(clipX0, Math.round((x + dx) * scale));
        clipY0 = Math.max(clipY0, Math.round((y + dy) * scale));
        clipX1 = Math.min(clipX1, Math.round((x + w + dx) * scale));
        clipY1 = Math.min(clipY1, Math.round((y + h + dy) * scale));
    }

    public void popClip() {
        float[] c = clips.pop();
        clipX0 = c[0];
        clipY0 = c[1];
        clipX1 = c[2];
        clipY1 = c[3];
    }

    /** Whether any part of the area is visible, for skipping rows of long lists. */
    public boolean isVisible(float x, float y, float w, float h) {
        return (x + dx) * scale < clipX1 && (x + w + dx) * scale > clipX0 && (y + dy) * scale < clipY1 && (y + h + dy) * scale > clipY0;
    }

    private int px(float x) {
        return Math.round((x + dx) * scale);
    }

    private int py(float y) {
        return Math.round((y + dy) * scale);
    }

    // --------------------------------------------------------------- quads

    /** Axis-aligned quad in pixels with a vertical gradient, cut at the clip area. */
    private void quad(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, int top, int bottom) {
        if (x1 <= clipX0 || x0 >= clipX1 || y1 <= clipY0 || y0 >= clipY1 || x1 <= x0 || y1 <= y0) {
            return;
        }
        top = Colors.fade(top, alpha);
        bottom = Colors.fade(bottom, alpha);
        if ((top | bottom) >>> 24 == 0) {
            return;
        }
        if (x0 < clipX0) {
            u0 += (u1 - u0) * (clipX0 - x0) / (x1 - x0);
            x0 = clipX0;
        }
        if (x1 > clipX1) {
            u1 -= (u1 - u0) * (x1 - clipX1) / (x1 - x0);
            x1 = clipX1;
        }
        if (y0 < clipY0) {
            float t = (clipY0 - y0) / (y1 - y0);
            v0 += (v1 - v0) * t;
            top = Colors.mix(top, bottom, t);
            y0 = clipY0;
        }
        if (y1 > clipY1) {
            float t = (y1 - clipY1) / (y1 - y0);
            v1 -= (v1 - v0) * t;
            bottom = Colors.mix(bottom, top, t);
            y1 = clipY1;
        }
        quads.vertex(x0, y0, u0, v0, top);
        quads.vertex(x0, y1, u0, v1, bottom);
        quads.vertex(x1, y1, u1, v1, bottom);
        quads.vertex(x1, y0, u1, v0, top);
    }

    private void sprite(Sprite s, float x0, float y0, float x1, float y1, int color) {
        quad(x0, y0, x1, y1, s.u0(), s.v0(), s.u1(), s.v1(), color, color);
    }

    private void solid(float x0, float y0, float x1, float y1, int top, int bottom) {
        Sprite w = Atlas.get().white();
        quad(x0, y0, x1, y1, w.u0(), w.v0(), w.u1(), w.v1(), top, bottom);
    }

    /** Free quad in pixels (corners in either order), cut at the clip area. */
    private void free(float[] x, float[] y, int[] color) {
        int n = 4;
        if ((x[2] - x[0]) * (y[3] - y[1]) > (x[3] - x[1]) * (y[2] - y[0])) {
            // Only counterclockwise faces are visible.
            swap(x, 1, 3);
            swap(y, 1, 3);
            int c = color[1];
            color[1] = color[3];
            color[3] = c;
        }
        boolean inside = true;
        for (int i = 0; i < 4; i++) {
            color[i] = Colors.fade(color[i], alpha);
            inside &= x[i] >= clipX0 && x[i] <= clipX1 && y[i] >= clipY0 && y[i] <= clipY1;
        }
        if (!inside) {
            for (int edge = 0; edge < 4 && n > 0; edge++) {
                float[] ox = new float[n + 2];
                float[] oy = new float[n + 2];
                int[] oc = new int[n + 2];
                int m = 0;
                for (int i = 0; i < n; i++) {
                    int j = (i + 1) % n;
                    float a = side(edge, x[i], y[i]);
                    float b = side(edge, x[j], y[j]);
                    if (a >= 0) {
                        ox[m] = x[i];
                        oy[m] = y[i];
                        oc[m++] = color[i];
                    }
                    if (a >= 0 != b >= 0) {
                        float t = a / (a - b);
                        ox[m] = x[i] + (x[j] - x[i]) * t;
                        oy[m] = y[i] + (y[j] - y[i]) * t;
                        oc[m++] = Colors.mix(color[i], color[j], t);
                    }
                }
                x = ox;
                y = oy;
                color = oc;
                n = m;
            }
        }
        Sprite w = Atlas.get().white();
        for (int i = 1; i + 1 < n; i += 2) {
            int last = Math.min(i + 2, n - 1);
            quads.vertex(x[0], y[0], w.u0(), w.v0(), color[0]);
            quads.vertex(x[i], y[i], w.u0(), w.v0(), color[i]);
            quads.vertex(x[i + 1], y[i + 1], w.u0(), w.v0(), color[i + 1]);
            quads.vertex(x[last], y[last], w.u0(), w.v0(), color[last]);
        }
    }

    private static void swap(float[] a, int i, int j) {
        float t = a[i];
        a[i] = a[j];
        a[j] = t;
    }

    private float side(int edge, float x, float y) {
        return switch (edge) {
            case 0 -> x - clipX0;
            case 1 -> clipX1 - x;
            case 2 -> y - clipY0;
            default -> clipY1 - y;
        };
    }

    // -------------------------------------------------------------- shapes

    public void rect(float x, float y, float w, float h, int color) {
        solid(px(x), py(y), px(x + w), py(y + h), color, color);
    }

    public void gradient(float x, float y, float w, float h, int top, int bottom) {
        solid(px(x), py(y), px(x + w), py(y + h), top, bottom);
    }

    /** A hairline that is at least one pixel thick. */
    public void separator(float x, float y, float w, int color) {
        int y0 = py(y);
        solid(px(x), y0, px(x + w), y0 + Math.max(1, Math.round(scale)), color, color);
    }

    public void round(float x, float y, float w, float h, float radius, int color) {
        round(x, y, w, h, radius, color, color);
    }

    public void round(float x, float y, float w, float h, float radius, int top, int bottom) {
        int x0 = px(x);
        int y0 = py(y);
        int x1 = px(x + w);
        int y1 = py(y + h);
        int r = Math.min(Math.round(radius * scale), Math.min(x1 - x0, y1 - y0) / 2);
        if (r <= 0) {
            solid(x0, y0, x1, y1, top, bottom);
            return;
        }
        float t = r / (float) Math.max(1, y1 - y0);
        int upper = Colors.mix(top, bottom, t);
        int lower = Colors.mix(bottom, top, t);
        Sprite c = corner(r, 0);
        quad(x0, y0, x0 + r, y0 + r, c.u0(), c.v0(), c.u1(), c.v1(), top, upper);
        quad(x1 - r, y0, x1, y0 + r, c.u1(), c.v0(), c.u0(), c.v1(), top, upper);
        quad(x0, y1 - r, x0 + r, y1, c.u0(), c.v1(), c.u1(), c.v0(), lower, bottom);
        quad(x1 - r, y1 - r, x1, y1, c.u1(), c.v1(), c.u0(), c.v0(), lower, bottom);
        solid(x0 + r, y0, x1 - r, y0 + r, top, upper);
        solid(x0, y0 + r, x1, y1 - r, upper, lower);
        solid(x0 + r, y1 - r, x1 - r, y1, lower, bottom);
    }

    public void border(float x, float y, float w, float h, float radius, float width, int color) {
        int x0 = px(x);
        int y0 = py(y);
        int x1 = px(x + w);
        int y1 = py(y + h);
        int b = Math.max(1, Math.round(width * scale));
        int r = Math.min(Math.round(radius * scale), Math.min(x1 - x0, y1 - y0) / 2);
        if (r > 0) {
            Sprite c = corner(r, b);
            quad(x0, y0, x0 + r, y0 + r, c.u0(), c.v0(), c.u1(), c.v1(), color, color);
            quad(x1 - r, y0, x1, y0 + r, c.u1(), c.v0(), c.u0(), c.v1(), color, color);
            quad(x0, y1 - r, x0 + r, y1, c.u0(), c.v1(), c.u1(), c.v0(), color, color);
            quad(x1 - r, y1 - r, x1, y1, c.u1(), c.v1(), c.u0(), c.v0(), color, color);
        }
        solid(x0 + r, y0, x1 - r, y0 + b, color, color);
        solid(x0 + r, y1 - b, x1 - r, y1, color, color);
        solid(x0, y0 + Math.max(r, b), x0 + b, y1 - Math.max(r, b), color, color);
        solid(x1 - b, y0 + Math.max(r, b), x1, y1 - Math.max(r, b), color, color);
    }

    public void circle(float cx, float cy, float r, int color) {
        round(cx - r, cy - r, 2 * r, 2 * r, r, color);
    }

    public void ring(float cx, float cy, float r, float width, int color) {
        border(cx - r, cy - r, 2 * r, 2 * r, r, width, color);
    }

    private static Sprite corner(int r, int border) {
        Corner key = new Corner(r, border);
        return Atlas.get().get(key, () -> {
            int[] a = new int[r * r];
            for (int y = 0; y < r; y++) {
                for (int x = 0; x < r; x++) {
                    double d = Math.hypot(r - x - 0.5, r - y - 0.5);
                    double c = Math.max(0, Math.min(1, r - d + 0.5));
                    if (border > 0) {
                        c -= Math.max(0, Math.min(1, r - border - d + 0.5));
                    }
                    a[y * r + x] = (int) Math.round(c * 255) << 24 | 0xFFFFFF;
                }
            }
            return Atlas.get().add(key, r, r, a, 0, 0);
        });
    }

    /** Soft shadow around a rounded rectangle. */
    public void shadow(float x, float y, float w, float h, float radius, float blur, int color) {
        int b = Math.max(1, Math.round(blur * scale));
        int r = Math.round(radius * scale);
        int t = r + 2 * b;
        int x0 = px(x) - b;
        int y0 = py(y) - b;
        int x1 = px(x + w) + b;
        int y1 = py(y + h) + b;
        t = Math.min(t, Math.min(x1 - x0, y1 - y0) / 2);
        Shadow key = new Shadow(r, b);
        int size = r + 2 * b;
        Sprite s = Atlas.get().get(key, () -> {
            int[] a = new int[size * size];
            for (int j = 0; j < size; j++) {
                for (int i = 0; i < size; i++) {
                    double qx = Math.max(0, b + r - i - 0.5);
                    double qy = Math.max(0, b + r - j - 0.5);
                    double d = qx > 0 && qy > 0 ? Math.hypot(qx, qy) - r : Math.max(b - i - 0.5, b - j - 0.5);
                    double k = Math.max(0, Math.min(1, (b - d) / (2 * b)));
                    a[j * size + i] = (int) Math.round(k * k * (3 - 2 * k) * 255) << 24 | 0xFFFFFF;
                }
            }
            return Atlas.get().add(key, size, size, a, 0, 0);
        });
        float eu = s.u1() - 0.5f / 2048;
        float ev = s.v1() - 0.5f / 2048;
        quad(x0, y0, x0 + t, y0 + t, s.u0(), s.v0(), s.u1(), s.v1(), color, color);
        quad(x1 - t, y0, x1, y0 + t, s.u1(), s.v0(), s.u0(), s.v1(), color, color);
        quad(x0, y1 - t, x0 + t, y1, s.u0(), s.v1(), s.u1(), s.v0(), color, color);
        quad(x1 - t, y1 - t, x1, y1, s.u1(), s.v1(), s.u0(), s.v0(), color, color);
        quad(x0 + t, y0, x1 - t, y0 + t, eu, s.v0(), eu, s.v1(), color, color);
        quad(x0 + t, y1 - t, x1 - t, y1, eu, s.v1(), eu, s.v0(), color, color);
        quad(x0, y0 + t, x0 + t, y1 - t, s.u0(), ev, s.u1(), ev, color, color);
        quad(x1 - t, y0 + t, x1, y1 - t, s.u1(), ev, s.u0(), ev, color, color);
        solid(x0 + t, y0 + t, x1 - t, y1 - t, color, color);
    }

    /** Anti-aliased line. */
    public void line(float x0, float y0, float x1, float y1, float width, int color) {
        float ax = (x0 + dx) * scale;
        float ay = (y0 + dy) * scale;
        float bx = (x1 + dx) * scale;
        float by = (y1 + dy) * scale;
        float len = (float) Math.hypot(bx - ax, by - ay);
        if (len < 0.01f) {
            return;
        }
        float nx = -(by - ay) / len;
        float ny = (bx - ax) / len;
        float half = Math.max(0.5f, width * scale / 2);
        float in = half - 0.5f;
        float out = half + 0.5f;
        int clear = color & 0xFFFFFF;
        free(new float[]{ax + nx * out, ax + nx * in, bx + nx * in, bx + nx * out},
                new float[]{ay + ny * out, ay + ny * in, by + ny * in, by + ny * out}, new int[]{clear, color, color, clear});
        if (in > 0) {
            free(new float[]{ax + nx * in, ax - nx * in, bx - nx * in, bx + nx * in},
                    new float[]{ay + ny * in, ay - ny * in, by - ny * in, by + ny * in}, new int[]{color, color, color, color});
        }
        free(new float[]{ax - nx * in, ax - nx * out, bx - nx * out, bx - nx * in},
                new float[]{ay - ny * in, ay - ny * out, by - ny * out, by - ny * in}, new int[]{color, clear, clear, color});
    }

    /** Convex polygon with up to four corners given as x, y pairs. */
    public void polygon(int color, float... points) {
        float[] x = new float[4];
        float[] y = new float[4];
        int n = points.length / 2;
        for (int i = 0; i < 4; i++) {
            x[i] = (points[2 * Math.min(i, n - 1)] + dx) * scale;
            y[i] = (points[2 * Math.min(i, n - 1) + 1] + dy) * scale;
        }
        // Both windings must be visible, as the GUI pipeline culls nothing.
        free(x, y, new int[]{color, color, color, color});
    }

    /** Quad between two points of a curve and a base line, for filled graphs. */
    public void area(float x0, float y0, float x1, float y1, float base, int top, int bottom) {
        free(new float[]{(x0 + dx) * scale, (x0 + dx) * scale, (x1 + dx) * scale, (x1 + dx) * scale},
                new float[]{(y0 + dy) * scale, (base + dy) * scale, (base + dy) * scale, (y1 + dy) * scale}, new int[]{top, bottom, bottom, top});
    }

    /** Arrow from one point to another, as used for moves. */
    public void arrow(float x0, float y0, float x1, float y1, float width, int color) {
        float len = (float) Math.hypot(x1 - x0, y1 - y0);
        if (len < 1) {
            return;
        }
        float ux = (x1 - x0) / len;
        float uy = (y1 - y0) / len;
        float head = width * 2.4f;
        float hx = x1 - ux * head;
        float hy = y1 - uy * head;
        float w = width / 2;
        polygon(color, x0 - uy * w, y0 + ux * w, x0 + uy * w, y0 - ux * w, hx + uy * w, hy - ux * w, hx - uy * w, hy + ux * w);
        float k = width * 1.35f;
        polygon(color, x1, y1, hx - uy * k, hy + ux * k, hx + uy * k, hy - ux * k);
    }

    // ---------------------------------------------------------------- text

    public float width(String text, TextStyle style) {
        return style.font().width(text, style.size() * scale) / scale;
    }

    /** Draws a line of text whose line box starts at y. */
    public void text(String text, float x, float y, TextStyle style, int color) {
        textCentered(text, x, y + style.lineHeight() / 2, style, color);
    }

    /** Draws a line of text whose capital letters are centered on cy. */
    public void textCentered(String text, float x, float cy, TextStyle style, int color) {
        float size = style.size() * scale;
        int baseline = Math.round((cy + dy) * scale + style.font().capHeight() * size / 2);
        if (baseline - size * 1.3f > clipY1 || baseline + size * 0.5f < clipY0) {
            return;
        }
        style.font().draw(text, (x + dx) * scale, baseline, size, (s, gx, gy) -> sprite(s, gx, gy, gx + s.width(), gy + s.height(), color));
    }

    public void label(String text, float x, float y, float w, float h, TextStyle style, int color, Align align) {
        String t = ellipsize(text, style, w + 0.5f);
        float tw = align == Align.LEFT ? 0 : width(t, style);
        textCentered(t, align == Align.LEFT ? x : align == Align.CENTER ? x + (w - tw) / 2 : x + w - tw, y + h / 2, style, color);
    }

    public String ellipsize(String text, TextStyle style, float maxWidth) {
        if (width(text, style) <= maxWidth) {
            return text;
        }
        int lo = 0;
        int hi = text.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (width(text.substring(0, mid) + "…", style) <= maxWidth) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return text.substring(0, lo).stripTrailing() + "…";
    }

    public List<String> wrap(String text, TextStyle style, float maxWidth) {
        return WRAPS.computeIfAbsent(new WrapKey(text, style, Math.round(maxWidth * scale)), k -> {
            List<String> lines = new ArrayList<>();
            for (String paragraph : text.split("\n", -1)) {
                StringBuilder line = new StringBuilder();
                for (String word : paragraph.split(" ")) {
                    String candidate = line.isEmpty() ? word : line + " " + word;
                    if (!line.isEmpty() && width(candidate, style) > maxWidth) {
                        lines.add(line.toString());
                        line.setLength(0);
                        candidate = word;
                    }
                    while (width(candidate, style) > maxWidth && candidate.length() > 1) {
                        int cut = candidate.length() - 1;
                        while (cut > 1 && width(candidate.substring(0, cut), style) > maxWidth) {
                            cut--;
                        }
                        lines.add(candidate.substring(0, cut));
                        candidate = candidate.substring(cut);
                    }
                    line.setLength(0);
                    line.append(candidate);
                }
                lines.add(line.toString());
            }
            return List.copyOf(lines);
        });
    }

    public float paragraphHeight(String text, TextStyle style, float maxWidth) {
        return wrap(text, style, maxWidth).size() * style.lineHeight();
    }

    /** Draws wrapped text and returns its height. */
    public float paragraph(String text, float x, float y, float maxWidth, TextStyle style, int color) {
        List<String> lines = wrap(text, style, maxWidth);
        for (int i = 0; i < lines.size(); i++) {
            text(lines.get(i), x, y + i * style.lineHeight(), style, color);
        }
        return lines.size() * style.lineHeight();
    }

    // -------------------------------------------------------------- images

    /** Draws an icon in a square whose center is given. */
    public void icon(String name, float cx, float cy, float size, int color) {
        int n = Math.max(6, Math.round(size * scale));
        IconKey key = new IconKey(name, n);
        Sprite s = Atlas.get().get(key, () -> Atlas.get().add(key, n, n, VectorImage.icon(name).mask(n, 2), 0, 0));
        int x = Math.round((cx + dx) * scale - n / 2f);
        int y = Math.round((cy + dy) * scale - n / 2f);
        sprite(s, x, y, x + n, y + n, color);
    }

    /** Draws a chess piece (a {@code Position} piece code) into a square. */
    public void piece(PieceArt art, int piece, float x, float y, float size, float opacity) {
        int n = Math.max(4, Math.round(size * scale));
        Sprite s = art.sprite(piece, n);
        int x0 = Math.round((x + dx) * scale);
        int y0 = Math.round((y + dy) * scale);
        sprite(s, x0, y0, x0 + n, y0 + n, Colors.alpha(-1, opacity));
    }
}
