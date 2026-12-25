package dev.ultimatechess.client.gfx;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Small vector graphics (icons and chess pieces) that are rasterized at exactly the size they are
 * shown at, so they stay crisp on every screen.
 */
public final class VectorImage {
    /** A filled and/or stroked path; colors are RGB, -1 means none. */
    public record Layer(int fill, int stroke, float width, float[][] outlines) {
    }

    private static Map<String, VectorImage> icons;
    private static Map<String, VectorImage> pieces;

    private final float size;
    private final List<Layer> layers;

    private VectorImage(float size, List<Layer> layers) {
        this.size = size;
        this.layers = layers;
    }

    public static VectorImage icon(String name) {
        load();
        VectorImage i = icons.get(name);
        if (i == null) {
            throw new IllegalArgumentException("Unknown icon " + name);
        }
        return i;
    }

    /** @param name for example "wK" or "bP" */
    public static VectorImage piece(String name) {
        load();
        return pieces.get(name);
    }

    private static synchronized void load() {
        if (icons != null) {
            return;
        }
        Map<String, VectorImage> i = new HashMap<>();
        Map<String, VectorImage> p = new HashMap<>();
        try (InputStream in = VectorImage.class.getResourceAsStream("/assets/ultimatechess/ui/vectors.txt");
             BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.US_ASCII))) {
            for (String line = r.readLine(); line != null; line = r.readLine()) {
                String[] f = line.split(" ", 3);
                List<Layer> layers = new ArrayList<>();
                for (String part : f[2].split("\\|")) {
                    if (f[0].equals("icon")) {
                        layers.add(new Layer(-1, 0xFFFFFF, 2, flatten(part)));
                    } else {
                        String[] l = part.split(";");
                        layers.add(new Layer(color(l[0]), color(l[1]), Float.parseFloat(l[2]), flatten(l[3])));
                    }
                }
                (f[0].equals("icon") ? i : p).put(f[1], new VectorImage(f[0].equals("icon") ? 24 : 45, List.copyOf(layers)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        pieces = p;
        icons = i;
    }

    private static int color(String s) {
        return s.equals("-") ? -1 : Integer.parseInt(s, 16);
    }

    /** Turns M/L/C/Z commands into polylines of x, y pairs. */
    private static float[][] flatten(String d) {
        List<float[]> out = new ArrayList<>();
        List<Float> cur = new ArrayList<>();
        float x = 0;
        float y = 0;
        int i = 0;
        while (i < d.length()) {
            char c = d.charAt(i++);
            int end = i;
            while (end < d.length() && "MLCZ".indexOf(d.charAt(end)) < 0) {
                end++;
            }
            String[] n = d.substring(i, end).trim().split("[ ,]");
            i = end;
            if (c == 'Z') {
                cur.add(cur.get(0));
                cur.add(cur.get(1));
                x = cur.get(0);
                y = cur.get(1);
            } else if (c == 'C') {
                float x1 = Float.parseFloat(n[0]);
                float y1 = Float.parseFloat(n[1]);
                float x2 = Float.parseFloat(n[2]);
                float y2 = Float.parseFloat(n[3]);
                float x3 = Float.parseFloat(n[4]);
                float y3 = Float.parseFloat(n[5]);
                int steps = 10;
                for (int s = 1; s <= steps; s++) {
                    float t = s / (float) steps;
                    float u = 1 - t;
                    cur.add(u * u * u * x + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x3);
                    cur.add(u * u * u * y + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y3);
                }
                x = x3;
                y = y3;
            } else {
                x = Float.parseFloat(n[0]);
                y = Float.parseFloat(n[1]);
                if (c == 'M' && !cur.isEmpty()) {
                    out.add(toArray(cur));
                    cur.clear();
                }
                cur.add(x);
                cur.add(y);
            }
        }
        if (!cur.isEmpty()) {
            out.add(toArray(cur));
        }
        return out.toArray(new float[0][]);
    }

    private static float[] toArray(List<Float> l) {
        float[] a = new float[l.size()];
        for (int i = 0; i < a.length; i++) {
            a[i] = l.get(i);
        }
        return a;
    }

    /** Coverage of the strokes as white pixels with alpha; meant for icons. */
    public int[] mask(int pixels, float strokeWidth) {
        float s = pixels / size;
        float[] cover = new float[pixels * pixels];
        for (Layer l : layers) {
            stroke(cover, pixels, l.outlines, s, strokeWidth * s);
        }
        int[] out = new int[cover.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = Math.round(cover[i] * 255) << 24 | 0xFFFFFF;
        }
        return out;
    }

    /** Recolors a layer: gets the RGB fill or stroke of the drawing and returns the one to use. */
    public interface Palette {
        int map(int rgb, boolean stroke);
    }

    public int[] image(int pixels, Palette palette) {
        float s = pixels / size;
        float[] r = new float[pixels * pixels];
        float[] g = new float[r.length];
        float[] b = new float[r.length];
        float[] a = new float[r.length];
        int edge = 0;
        for (Layer l : layers) {
            if (l.fill >= 0) {
                float[] cover = new float[r.length];
                fill(cover, pixels, l.outlines, s);
                blend(r, g, b, a, cover, palette.map(l.fill, false));
            }
            if (l.stroke >= 0) {
                float[] cover = new float[r.length];
                stroke(cover, pixels, l.outlines, s, l.width * s);
                edge = palette.map(l.stroke, true);
                blend(r, g, b, a, cover, edge);
            }
        }
        int[] out = new int[r.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = a[i] <= 0.002f ? edge & 0xFFFFFF
                    : Math.round(a[i] * 255) << 24 | Math.round(r[i] / a[i] * 255) << 16 | Math.round(g[i] / a[i] * 255) << 8 | Math.round(b[i] / a[i] * 255);
        }
        return out;
    }

    private static void blend(float[] r, float[] g, float[] b, float[] a, float[] cover, int rgb) {
        float cr = (rgb >> 16 & 255) / 255f;
        float cg = (rgb >> 8 & 255) / 255f;
        float cb = (rgb & 255) / 255f;
        for (int i = 0; i < a.length; i++) {
            float c = cover[i];
            if (c > 0) {
                r[i] = r[i] * (1 - c) + cr * c;
                g[i] = g[i] * (1 - c) + cg * c;
                b[i] = b[i] * (1 - c) + cb * c;
                a[i] = a[i] * (1 - c) + c;
            }
        }
    }

    /** Adds a stroke with round caps and joins; coverage follows the distance to the line. */
    private static void stroke(float[] cover, int n, float[][] outlines, float scale, float width) {
        float half = Math.max(width, 1) / 2;
        float strength = Math.min(1, width);
        for (float[] p : outlines) {
            for (int k = 0; k < p.length; k += 2) {
                int next = k + 2 < p.length ? k + 2 : k;
                if (next == k && p.length > 2) {
                    break;
                }
                float x0 = p[k] * scale;
                float y0 = p[k + 1] * scale;
                float dx = p[next] * scale - x0;
                float dy = p[next + 1] * scale - y0;
                float len = dx * dx + dy * dy;
                int left = Math.max(0, (int) Math.floor(Math.min(x0, x0 + dx) - half - 1));
                int right = Math.min(n - 1, (int) Math.ceil(Math.max(x0, x0 + dx) + half + 1));
                int top = Math.max(0, (int) Math.floor(Math.min(y0, y0 + dy) - half - 1));
                int bottom = Math.min(n - 1, (int) Math.ceil(Math.max(y0, y0 + dy) + half + 1));
                for (int y = top; y <= bottom; y++) {
                    for (int x = left; x <= right; x++) {
                        float px = x + 0.5f - x0;
                        float py = y + 0.5f - y0;
                        float t = len == 0 ? 0 : Math.max(0, Math.min(1, (px * dx + py * dy) / len));
                        float ex = px - t * dx;
                        float ey = py - t * dy;
                        float c = strength * Math.max(0, Math.min(1, half + 0.5f - (float) Math.sqrt(ex * ex + ey * ey)));
                        if (c > cover[y * n + x]) {
                            cover[y * n + x] = c;
                        }
                    }
                }
            }
        }
    }

    /** Fills the outlines with 4 x 4 samples per pixel using the non-zero winding rule. */
    private static void fill(float[] cover, int n, float[][] outlines, float scale) {
        final int sub = 4;
        int[] winding = new int[n * sub + 1];
        for (int row = 0; row < n * sub; row++) {
            float y = (row + 0.5f) / sub;
            java.util.Arrays.fill(winding, 0);
            for (float[] p : outlines) {
                int count = p.length / 2;
                for (int k = 0; k < count; k++) {
                    int m = (k + 1) % count;
                    float y0 = p[2 * k + 1] * scale;
                    float y1 = p[2 * m + 1] * scale;
                    if (y0 <= y != y1 <= y) {
                        float x = (p[2 * k] + (y - y0) / (y1 - y0) * (p[2 * m] - p[2 * k])) * scale;
                        int cell = Math.max(0, Math.min(n * sub, Math.round(x * sub)));
                        winding[cell] += y1 > y0 ? 1 : -1;
                    }
                }
            }
            int w = 0;
            for (int x = 0; x < n * sub; x++) {
                w += winding[x];
                if (w != 0) {
                    cover[row / sub * n + x / sub] += 1f / (sub * sub);
                }
            }
        }
        for (int i = 0; i < cover.length; i++) {
            cover[i] = Math.min(1, cover[i]);
        }
    }
}
