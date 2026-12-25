package dev.ultimatechess.client.world;

import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.model.Mesh;
import dev.ultimatechess.client.model.Profile;

/**
 * Builds the furniture around the pieces: squares, frame, table or projector and the seats.
 * Coordinates are blocks relative to the middle of the board on the ground; White sits at positive z.
 */
final class BoardModel {
    private static final int PLAIN = 0;
    private static final int METAL = 5;
    private static final int FELT = 6;
    private static final int GRID = 7;
    /** Half the width of the frame in squares. */
    static final float FRAME = 4.45f;
    /** Half the width including the trays for captured pieces. */
    static final float TRAY = 5.7f;

    private final Baked out = new Baked();
    private final float cos;
    private final float sin;
    private final float u;
    private final float top;
    private final float size;
    private final BoardLook look;

    private BoardModel(WorldBoard b) {
        cos = b.cos();
        sin = b.sin();
        u = b.unit();
        top = b.surface();
        size = b.size();
        look = b.look();
    }

    static Baked build(WorldBoard b) {
        BoardModel m = new BoardModel(b);
        switch (b.kind()) {
            case WOODEN -> m.wooden(b.isTable());
            case ELECTRIC -> m.electric(b.isTable());
            case CHESS_COM -> m.modern(b.isTable());
        }
        return m.out;
    }

    // ------------------------------------------------------------- helpers

    private void point(int corner, float x, float y, float z, float tu, float tv, int tile, float nx, float ny, float nz, int color, boolean glow) {
        out.set(corner, x * cos + z * sin, y, -x * sin + z * cos, Baked.u(tile, tu), Baked.v(tile, tv), glow ? 0 : nx * cos + nz * sin, glow ? 1 : ny,
                glow ? 0 : -nx * sin + nz * cos, color);
    }

    /** Quad with counter-clockwise corners seen from outside; {@code uv} holds four texture corners. */
    private void quad(float[] a, float[] b, float[] c, float[] d, float[] uv, int tile, int color, int cell) {
        float ux = c[0] - a[0];
        float uy = c[1] - a[1];
        float uz = c[2] - a[2];
        float vx = d[0] - b[0];
        float vy = d[1] - b[1];
        float vz = d[2] - b[2];
        float nx = uy * vz - uz * vy;
        float ny = uz * vx - ux * vz;
        float nz = ux * vy - uy * vx;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        float k = len < 1e-9f ? 0 : 1 / len;
        float[][] p = {a, b, c, d};
        for (int i = 0; i < 4; i++) {
            point(i, p[i][0], p[i][1], p[i][2], uv[2 * i], uv[2 * i + 1], tile, nx * k, ny * k, nz * k, color, cell == Baked.GLOW);
        }
        out.close(cell);
    }

    private static final float[] FULL = {0, 0, 0, 1, 1, 1, 1, 0};

    /** Horizontal rectangle facing up. */
    private void floor(float x0, float z0, float x1, float z1, float y, int tile, int color, int cell) {
        quad(new float[]{x0, y, z0}, new float[]{x0, y, z1}, new float[]{x1, y, z1}, new float[]{x1, y, z0}, FULL, tile, color, cell);
    }

    /** Box whose long faces are split so that the grain keeps its size. */
    private void box(float x0, float y0, float z0, float x1, float y1, float z1, int tile, int color, int cell) {
        float w = x1 - x0;
        float d = z1 - z0;
        float h = y1 - y0;
        int nx = steps(w);
        int nz = steps(d);
        for (int i = 0; i < nx; i++) {
            float a = x0 + w * i / nx;
            float b = x0 + w * (i + 1) / nx;
            boolean flip = (i & 1) == 1;
            float l = flip ? 1 : 0;
            float r = 1 - l;
            float s = Math.min(1, h / 1.1f);
            quad(new float[]{a, y0, z1}, new float[]{b, y0, z1}, new float[]{b, y1, z1}, new float[]{a, y1, z1}, new float[]{0, l * s, 0, r * s, 1, r * s, 1, l * s}, tile, color, cell);
            quad(new float[]{b, y0, z0}, new float[]{a, y0, z0}, new float[]{a, y1, z0}, new float[]{b, y1, z0}, new float[]{0, l * s, 0, r * s, 1, r * s, 1, l * s}, tile, color, cell);
        }
        for (int i = 0; i < nz; i++) {
            float a = z0 + d * i / nz;
            float b = z0 + d * (i + 1) / nz;
            quad(new float[]{x1, y0, b}, new float[]{x1, y0, a}, new float[]{x1, y1, a}, new float[]{x1, y1, b}, FULL, tile, color, cell);
            quad(new float[]{x0, y0, a}, new float[]{x0, y0, b}, new float[]{x0, y1, b}, new float[]{x0, y1, a}, FULL, tile, color, cell);
        }
        for (int i = 0; i < nx; i++) {
            for (int j = 0; j < nz; j++) {
                float a = x0 + w * i / nx;
                float b = x0 + w * (i + 1) / nx;
                float c = z0 + d * j / nz;
                float e = z0 + d * (j + 1) / nz;
                boolean along = w >= d;
                float[] uv = along ? new float[]{0, 0, 1, 0, 1, 1, 0, 1} : FULL;
                quad(new float[]{a, y1, c}, new float[]{a, y1, e}, new float[]{b, y1, e}, new float[]{b, y1, c}, uv, tile, color, cell);
                quad(new float[]{a, y0, e}, new float[]{a, y0, c}, new float[]{b, y0, c}, new float[]{b, y0, e}, uv, tile, Baked.shade(color, 0.7f), cell);
            }
        }
    }

    private int steps(float length) {
        return Math.max(1, Math.round(length / Math.max(0.7f, u * 3)));
    }

    /**
     * Ring of four mitred beams around the squares.
     *
     * @param inner half width of the opening, {@code outer} half width of the frame, both in blocks
     */
    private void frame(float inner, float outer, float y, float lip, float height, int tile, int color, int cell) {
        for (int side = 0; side < 4; side++) {
            int n = steps(2 * outer);
            for (int i = 0; i < n; i++) {
                float t0 = i / (float) n;
                float t1 = (i + 1) / (float) n;
                float o0 = -outer + 2 * outer * t0;
                float o1 = -outer + 2 * outer * t1;
                float i0 = Math.max(-inner, Math.min(inner, o0));
                float i1 = Math.max(-inner, Math.min(inner, o1));
                float[] uv = (i & 1) == 0 ? new float[]{1, 0, 0, 0, 0, 1, 1, 1} : new float[]{1, 1, 0, 1, 0, 0, 1, 0};
                quad(turn(side, i0, y + lip, inner), turn(side, o0, y + lip * 0.4f, outer), turn(side, o1, y + lip * 0.4f, outer), turn(side, i1, y + lip, inner), uv, tile, color, cell);
                quad(turn(side, o0, y - height, outer), turn(side, o1, y - height, outer), turn(side, o1, y + lip * 0.4f, outer), turn(side, o0, y + lip * 0.4f, outer),
                        new float[]{1, 0, 1, 1, 0.55f, 1, 0.55f, 0}, tile, Baked.shade(color, 0.92f), cell);
            }
            // Inner edge down to the squares
            quad(turn(side, inner, y - 0.01f, inner), turn(side, -inner, y - 0.01f, inner), turn(side, -inner, y + lip, inner), turn(side, inner, y + lip, inner), FULL, PLAIN,
                    Baked.shade(color, 0.6f), cell);
        }
    }

    /** Point of a beam: {@code a} along the side, {@code d} away from the middle. */
    private static float[] turn(int side, float a, float y, float d) {
        return switch (side) {
            case 0 -> new float[]{a, y, d};
            case 1 -> new float[]{d, y, -a};
            case 2 -> new float[]{-a, y, -d};
            default -> new float[]{-d, y, a};
        };
    }

    private void squares(int light, int dark, int lightTile, int darkTile, float gap) {
        for (int r = 0; r < 8; r++) {
            for (int f = 0; f < 8; f++) {
                boolean isLight = (r + f) % 2 == 1;
                float x = (f - 4) * u + gap;
                float z = (3 - r) * u + gap;
                float w = u - 2 * gap;
                int h = (f * 73 + r * 151) ^ (f * r * 31);
                // Every square is cut from another part of the plank and slightly different in tone.
                float s = 0.94f + (h >> 3 & 7) / 7f * 0.1f;
                float u0 = (h & 1) * 0.35f;
                float v0 = (h >> 1 & 1) * 0.35f;
                float[] uv = {u0, v0, u0, v0 + 0.65f, u0 + 0.65f, v0 + 0.65f, u0 + 0.65f, v0};
                if ((h >> 2 & 1) == 1) {
                    uv = new float[]{uv[4], uv[5], uv[6], uv[7], uv[0], uv[1], uv[2], uv[3]};
                }
                quad(new float[]{x, top, z}, new float[]{x, top, z + w}, new float[]{x + w, top, z + w}, new float[]{x + w, top, z}, uv,
                        isLight ? lightTile : darkTile, Baked.shade(isLight ? light : dark, s), r * 8 + f);
            }
        }
    }

    private void lathe(Profile p, float x, float y, float z, float scale, float scaleY, int color, int accent, int tile, boolean glow) {
        Mesh.Builder b = new Mesh.Builder();
        b.lathe(p, 28, null);
        out.mesh(b.build(), x * cos + z * sin, y, -x * sin + z * cos, cos, sin, scale, scaleY, new int[]{color, color, accent}, tile, glow);
    }

    private void glowRing(float r0, float r1, float y, float height, float x, float z, int color) {
        Mesh.Builder b = new Mesh.Builder().tone(Mesh.ACCENT);
        b.lathe(new Profile(1, r0, 0).line(r1, 0).line(r1, height).line(r0, height).line(r0, 0), 40, null);
        out.mesh(b.build(), x * cos + z * sin, y, -x * sin + z * cos, cos, sin, 1, 1, new int[]{color, color, color}, PLAIN, true);
    }

    // -------------------------------------------------------------- wooden

    private void wooden(boolean table) {
        var w = look.wood();
        squares(w.light, w.dark, w.lightTile, w.darkTile, 0);
        float inner = 4 * u;
        float outer = FRAME * u;
        int inlay = Colors.mix(w.light, 0xFFD9A441, 0.45f);
        // Fine inlay between squares and frame
        float line = 0.055f * u;
        frame(inner, inner + line, top, 0.0015f, 0, PLAIN, inlay, Baked.BODY);
        frame(inner + line, outer, top, 0.03f * u, table ? 0.05f : top, w.darkTile, w.frame, Baked.BODY);
        if (!table) {
            return;
        }
        float y1 = top - 0.05f;
        float y0 = y1 - 0.055f;
        float tx = TRAY * u;
        float tz = 4.75f * u;
        box(-tx, y0, -tz, tx, y1, tz, w.darkTile, Colors.mix(w.frame, w.dark, 0.35f), Baked.BODY);
        // Moulding below the table top
        box(-tx + 0.05f, y0 - 0.05f, -tz + 0.05f, tx - 0.05f, y0, tz - 0.05f, w.darkTile, Baked.shade(w.frame, 0.85f), Baked.BODY);
        // Felt trays for captured pieces
        for (int s = -1; s <= 1; s += 2) {
            float a = s * (FRAME + 0.06f) * u;
            float b = s * (TRAY - 0.1f) * u;
            floor(Math.min(a, b), -4.45f * u, Math.max(a, b), 4.45f * u, y1 + 0.002f, FELT, 0xFF2E5A41, Baked.BODY);
        }
        pedestal(y0 - 0.05f, w.frame, w.darkTile);
        stool(1, w.frame, w.darkTile, 0xFFB99B63);
        stool(-1, w.frame, w.darkTile, 0xFF6B2B2B);
    }

    private void pedestal(float height, int color, int tile) {
        float s = 0.55f + 0.28f * size;
        float h = height;
        Profile p = new Profile(5, 0.02f, 0).line(0.5f, 0).line(0.52f, 0.02f).line(0.52f, 0.05f).curve(0.48f, 0.085f, 0.36f, 0.1f).curve(0.17f, 0.12f, 0.12f, 0.24f * h)
                .bead(0.03f, 0.022f).curve(0.2f, 0.45f * h, 0.105f, 0.66f * h).bead(0.03f, 0.022f).curve(0.1f, 0.84f * h, 0.2f, 0.93f * h).line(0.3f, h);
        lathe(p, 0, 0, 0, s, 1, color, color, tile, false);
    }

    private void stool(int side, int color, int tile, int cushion) {
        float z = side * seatDistance(size);
        float h = 0.5f;
        Profile p = new Profile(4, 0.02f, 0).line(0.2f, 0).line(0.21f, 0.03f).curve(0.18f, 0.055f, 0.08f, 0.07f).curve(0.045f, 0.11f, 0.05f, 0.24f).bead(0.025f, 0.018f)
                .curve(0.045f, 0.38f, 0.13f, 0.44f).line(0.215f, 0.455f).line(0.225f, 0.47f).line(0.225f, h);
        lathe(p, 0, 0, z, 1, 1, color, color, tile, false);
        Profile c = new Profile(5, 0.225f, h).curve(0.235f, h + 0.05f, 0.17f, h + 0.06f).curve(0.08f, h + 0.066f, 0, h + 0.06f);
        lathe(c, 0, 0, z, 1, 1, cushion, cushion, FELT, false);
    }

    /** Distance of the seats from the middle of a table. */
    static float seatDistance(float size) {
        return size / 2 + 0.55f;
    }

    // ------------------------------------------------------------ electric

    private void electric(boolean table) {
        int glow = look.glow();
        int slab = 0xFF1A212B;
        squares(0xFF35506A, 0xFF101A26, GRID, GRID, 0.02f * u);
        // Lines of light between the squares
        float t = 0.017f * u;
        for (int i = 0; i <= 8; i++) {
            float a = (i - 4) * u;
            int c = Baked.shade(glow, i % 8 == 0 ? 1 : 0.62f);
            floor(a - t, -4 * u - t, a + t, 4 * u + t, top - 0.001f, PLAIN, c, Baked.GLOW);
            floor(-4 * u - t, a - t, 4 * u + t, a + t, top - 0.0012f, PLAIN, c, Baked.GLOW);
        }
        float inner = 4.02f * u;
        float outer = FRAME * u;
        frame(inner, outer, top, 0.02f * u, 0.05f, METAL, slab, Baked.BODY);
        // Glowing band around the slab, dark body below
        band(outer + 0.004f, top - 0.05f, top - 0.032f, glow);
        box(-outer, top - 0.12f, -outer, outer, top - 0.05f, outer, METAL, slab, Baked.BODY);
        box(-outer * 0.82f, top - 0.17f, -outer * 0.82f, outer * 0.82f, top - 0.12f, outer * 0.82f, METAL, 0xFF11161D, Baked.BODY);
        band(outer * 0.82f + 0.003f, top - 0.15f, top - 0.135f, Baked.shade(glow, 0.8f));
        if (!table) {
            return;
        }
        // Projector on the ground
        float s = 0.5f + 0.25f * size;
        Profile p = new Profile(4, 0.02f, 0).line(0.5f, 0).line(0.5f, 0.05f).line(0.44f, 0.09f).line(0.32f, 0.11f).line(0.3f, 0.17f).line(0.2f, 0.19f).line(0, 0.19f);
        lathe(p, 0, 0, 0, s, 1, 0xFF262F3B, glow, METAL, false);
        glowRing(0.45f * s, 0.505f * s, 0.02f, 0.014f, 0, 0, glow);
        glowRing(0.13f * s, 0.18f * s, 0.186f, 0.01f, 0, 0, Colors.mix(glow, 0xFFFFFFFF, 0.5f));
        for (int side = -1; side <= 1; side += 2) {
            float z = side * seatDistance(size);
            Profile d = new Profile(4, 0.02f, 0).line(0.14f, 0.01f).line(0.22f, 0.05f).line(0.235f, 0.08f).line(0.2f, 0.1f).line(0, 0.1f);
            lathe(d, 0, 0.46f, z, 1, 1, 0xFF2A3440, glow, METAL, false);
            glowRing(0.225f, 0.243f, 0.46f + 0.05f, 0.012f, 0, z, side > 0 ? Colors.mix(glow, 0xFFFFFFFF, 0.55f) : glow);
            glowRing(0.05f, 0.1f, 0.445f, 0.01f, 0, z, glow);
        }
    }

    private void band(float r, float y0, float y1, int color) {
        for (int side = 0; side < 4; side++) {
            quad(turn(side, -r, y0, r), turn(side, r, y0, r), turn(side, r, y1, r), turn(side, -r, y1, r), FULL, PLAIN, color, Baked.GLOW);
        }
    }

    // ----------------------------------------------------------- chess.com

    private void modern(boolean table) {
        squares(0xFFEBECD0, 0xFF6F9350, PLAIN, PLAIN, 0);
        float inner = 4 * u;
        float outer = FRAME * u;
        int body = 0xFFF2F1EC;
        frame(inner, inner + 0.05f * u, top, 0.0015f, 0, PLAIN, 0xFF4F6B39, Baked.BODY);
        frame(inner + 0.05f * u, outer, top, 0.02f * u, table ? 0.05f : top, PLAIN, body, Baked.BODY);
        if (!table) {
            return;
        }
        float y1 = top - 0.05f;
        float tx = TRAY * u;
        float tz = 4.75f * u;
        box(-tx, y1 - 0.045f, -tz, tx, y1, tz, PLAIN, 0xFF3A3F47, Baked.BODY);
        for (int s = -1; s <= 1; s += 2) {
            float a = s * (FRAME + 0.06f) * u;
            float b = s * (TRAY - 0.1f) * u;
            floor(Math.min(a, b), -4.45f * u, Math.max(a, b), 4.45f * u, y1 + 0.002f, FELT, 0xFF565E68, Baked.BODY);
        }
        float w = 0.09f + 0.02f * size;
        box(-w, 0.05f, -w * 2.4f, w, y1 - 0.045f, w * 2.4f, METAL, 0xFFB9BEC6, Baked.BODY);
        float f = 0.3f + 0.14f * size;
        box(-f, 0, -f, f, 0.05f, f, METAL, 0xFF4A5058, Baked.BODY);
        for (int side = -1; side <= 1; side += 2) {
            float z = side * seatDistance(size);
            Profile p = new Profile(3, 0.02f, 0).line(0.2f, 0).line(0.2f, 0.02f).line(0.035f, 0.04f).line(0.035f, 0.44f).line(0.12f, 0.47f).line(0.21f, 0.48f);
            lathe(p, 0, 0, z, 1, 1, 0xFFB9BEC6, 0xFFB9BEC6, METAL, false);
            Profile c = new Profile(4, 0.21f, 0.48f).curve(0.24f, 0.51f, 0.21f, 0.55f).curve(0.1f, 0.56f, 0, 0.555f);
            lathe(c, 0, 0, z, 1, 1, side > 0 ? 0xFFE9E8E2 : 0xFF3B4149, 0, FELT, false);
        }
    }
}
