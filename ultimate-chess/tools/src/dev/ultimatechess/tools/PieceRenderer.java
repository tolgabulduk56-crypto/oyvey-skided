package dev.ultimatechess.tools;

import dev.ultimatechess.client.model.Mesh;
import dev.ultimatechess.client.model.PieceMeshes;
import dev.ultimatechess.client.model.PieceStyle;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Software renderer for the piece meshes. Writes the sheet of the "Staunton" 2D set, or with
 * "preview" an overview of all styles.
 *
 * <pre>java ... PieceRenderer sheet|preview out.png [size]</pre>
 */
public final class PieceRenderer {
    private static final int SS = 4;
    /** Tall pieces are pressed together in the 2D set so that they fill their square. */
    private static final double[] SQUASH = {0, 0.88, 0.86, 0.8, 0.88, 0.69, 0.64};

    public static void main(String[] args) throws Exception {
        int size = args.length > 2 ? Integer.parseInt(args[2]) : 256;
        boolean preview = args[0].equals("preview");
        int rows = preview ? 9 : 2;
        BufferedImage out = new BufferedImage(size * 6, size * rows, BufferedImage.TYPE_INT_ARGB);
        for (int row = 0; row < rows; row++) {
            for (int type = 1; type <= 6; type++) {
                PieceStyle style = preview ? PieceStyle.values()[row / 3] : PieceStyle.STAUNTON;
                int lod = preview ? row % 3 : 0;
                boolean black = preview ? (type + row) % 2 == 0 : row == 1;
                draw(out, (type - 1) * size, row * size, size, PieceMeshes.get(style, type, lod), black, type == 2 ? preview ? 25 : 0 : type == 3 ? -55 : 0, preview ? 25 : 16, preview ? 1 : SQUASH[type]);
            }
        }
        ImageIO.write(out, "png", new File(args[1]));
    }

    private static void draw(BufferedImage out, int ox, int oy, int size, Mesh m, boolean black, double yaw, double pitch, double squash) {
        int n = size * SS;
        float[] depth = new float[n * n];
        java.util.Arrays.fill(depth, -1e9f);
        float[][] color = new float[n * n][];
        double cy = Math.cos(Math.toRadians(yaw));
        double sy = Math.sin(Math.toRadians(yaw));
        double cp = Math.cos(Math.toRadians(pitch));
        double sp = Math.sin(Math.toRadians(pitch));
        double scale = n / 1.86 * (squash < 1 ? 1.44 : 1);
        float[][] v = new float[4][];
        for (int q = 0; q < m.vertices; q += 4) {
            for (int k = 0; k < 4; k++) {
                int i = (q + k) * Mesh.STRIDE;
                float[] d = m.data;
                double x = d[i] * cy + d[i + 2] * sy;
                double z = -d[i] * sy + d[i + 2] * cy;
                double y = d[i + 1] * squash * cp - z * sp;
                double zz = d[i + 1] * squash * sp + z * cp;
                double nx = d[i + 3] * cy + d[i + 5] * sy;
                double nz = -d[i + 3] * sy + d[i + 5] * cy;
                double ny = d[i + 4] / squash * cp - nz * sp;
                double nzz = d[i + 4] / squash * sp + nz * cp;
                v[k] = new float[]{(float) (n / 2.0 + x * scale), (float) (n * (squash < 1 ? 0.865 : 0.93) - y * scale), (float) zz, (float) nx, (float) ny, (float) nzz, d[i + 8], d[i + 9], d[i + 1]};
            }
            triangle(depth, color, n, v[0], v[1], v[2], black);
            triangle(depth, color, n, v[0], v[2], v[3], black);
        }
        // Dark rim so that pieces stand out on squares of their own color.
        boolean[] solid = new boolean[n * n];
        for (int i = 0; i < solid.length; i++) {
            solid[i] = color[i] != null;
        }
        int rim = Math.max(1, Math.round(n * 0.011f));
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float r = 0;
                float g = 0;
                float b = 0;
                float a = 0;
                for (int j = 0; j < SS; j++) {
                    for (int i = 0; i < SS; i++) {
                        int px = x * SS + i;
                        int py = y * SS + j;
                        float[] c = color[py * n + px];
                        if (c == null && near(solid, n, px, py, rim)) {
                            c = black ? new float[]{0.05f, 0.04f, 0.035f} : new float[]{0.23f, 0.16f, 0.1f};
                        }
                        if (c != null) {
                            r += c[0];
                            g += c[1];
                            b += c[2];
                            a++;
                        }
                    }
                }
                if (a > 0) {
                    out.setRGB(ox + x, oy + y, Math.round(a * 255 / (SS * SS)) << 24 | b(r / a) << 16 | b(g / a) << 8 | b(b / a));
                }
            }
        }
    }

    private static boolean near(boolean[] solid, int n, int x, int y, int r) {
        for (int j = -r; j <= r; j++) {
            for (int i = -r; i <= r; i++) {
                int px = x + i;
                int py = y + j;
                if (i * i + j * j <= r * r && px >= 0 && py >= 0 && px < n && py < n && solid[py * n + px]) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int b(float f) {
        return Math.max(0, Math.min(255, Math.round((float) Math.pow(f, 1 / 1.1) * 255)));
    }

    private static void triangle(float[] depth, float[][] color, int n, float[] a, float[] b, float[] c, boolean black) {
        float area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
        // Counter-clockwise faces look at the viewer; the image's y axis points down.
        if (area >= 0) {
            return;
        }
        int x0 = Math.max(0, (int) Math.min(a[0], Math.min(b[0], c[0])));
        int x1 = Math.min(n - 1, (int) Math.max(a[0], Math.max(b[0], c[0])) + 1);
        int y0 = Math.max(0, (int) Math.min(a[1], Math.min(b[1], c[1])));
        int y1 = Math.min(n - 1, (int) Math.max(a[1], Math.max(b[1], c[1])) + 1);
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                float px = x + 0.5f;
                float py = y + 0.5f;
                float wa = ((b[0] - px) * (c[1] - py) - (b[1] - py) * (c[0] - px)) / area;
                float wb = ((c[0] - px) * (a[1] - py) - (c[1] - py) * (a[0] - px)) / area;
                float wc = 1 - wa - wb;
                if (wa < 0 || wb < 0 || wc < 0) {
                    continue;
                }
                float z = wa * a[2] + wb * b[2] + wc * c[2];
                if (z > depth[y * n + x]) {
                    depth[y * n + x] = z;
                    float[] p = new float[9];
                    for (int k = 3; k < 9; k++) {
                        p[k] = wa * a[k] + wb * b[k] + wc * c[k];
                    }
                    color[y * n + x] = shade(p, black);
                }
            }
        }
    }

    private static float[] shade(float[] p, boolean black) {
        double l = Math.sqrt(p[3] * p[3] + p[4] * p[4] + p[5] * p[5]);
        double nx = p[3] / l;
        double ny = p[4] / l;
        double nz = p[5] / l;
        double diffuse = Math.max(0, nx * -0.5 + ny * 0.55 + nz * 0.67);
        double fill = Math.max(0, nx * 0.75 + ny * 0.1 + nz * 0.5);
        double hz = 0.67 + 1;
        double hl = Math.sqrt(0.5 * 0.5 + 0.55 * 0.55 + hz * hz);
        double spec = Math.pow(Math.max(0, (nx * -0.5 + ny * 0.55 + nz * hz) / hl), 42);
        double light = (0.36 + 0.62 * diffuse + 0.16 * fill) * p[6];
        double[] base = Math.round(p[7]) == Mesh.DARK ? new double[]{0.09, 0.07, 0.06} : black ? new double[]{0.36, 0.24, 0.17} : new double[]{0.98, 0.86, 0.66};
        double s = spec * (black ? 0.42 : 0.35);
        return new float[]{(float) Math.min(1, base[0] * light + s), (float) Math.min(1, base[1] * light + s), (float) Math.min(1, base[2] * light + s * 0.9)};
    }
}
