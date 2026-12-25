package dev.ultimatechess.client.world;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ultimatechess.client.model.Mesh;
import java.util.Arrays;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * Quads in world orientation, ready to be written with nothing but an offset. Back faces are skipped
 * before they are written, which halves the work for the graphics card.
 */
final class Baked {
    static final int FULL_LIGHT = 0xF000F0;
    /** Light cell of parts that glow by themselves. */
    static final int GLOW = 65;
    /** Light cell of everything that does not belong to a square. */
    static final int BODY = 64;
    private static final float TILE = 0.25f;
    private static final float INSET = 0.6f / 512;

    /** Floats per vertex: x y z u v nx ny nz. */
    private float[] f = new float[8 * 4 * 128];
    private int[] color = new int[4 * 128];
    /** Per quad: face normal and distance from the origin. */
    private float[] plane = new float[4 * 128];
    private byte[] cell = new byte[128];
    private int quads;

    int vertices() {
        return quads * 4;
    }

    private void grow() {
        if (quads == cell.length) {
            int n = quads * 2;
            f = Arrays.copyOf(f, n * 32);
            color = Arrays.copyOf(color, n * 4);
            plane = Arrays.copyOf(plane, n * 4);
            cell = Arrays.copyOf(cell, n);
        }
    }

    static float u(int tile, float u) {
        return (tile % 4 + INSET / TILE + u * (1 - 2 * INSET / TILE)) * TILE;
    }

    static float v(int tile, float v) {
        return (tile / 4 + INSET / TILE + v * (1 - 2 * INSET / TILE)) * TILE;
    }

    void set(int corner, float x, float y, float z, float u, float v, float nx, float ny, float nz, int argb) {
        if (corner == 0) {
            grow();
        }
        int i = (quads * 4 + corner) * 8;
        f[i] = x;
        f[i + 1] = y;
        f[i + 2] = z;
        f[i + 3] = u;
        f[i + 4] = v;
        f[i + 5] = nx;
        f[i + 6] = ny;
        f[i + 7] = nz;
        color[quads * 4 + corner] = argb;
    }

    /** Completes the quad whose four corners were set. */
    void close(int lightCell) {
        int i = quads * 32;
        float ux = f[i + 16] - f[i];
        float uy = f[i + 17] - f[i + 1];
        float uz = f[i + 18] - f[i + 2];
        float vx = f[i + 24] - f[i + 8];
        float vy = f[i + 25] - f[i + 9];
        float vz = f[i + 26] - f[i + 10];
        int p = quads * 4;
        plane[p] = uy * vz - uz * vy;
        plane[p + 1] = uz * vx - ux * vz;
        plane[p + 2] = ux * vy - uy * vx;
        plane[p + 3] = plane[p] * f[i] + plane[p + 1] * f[i + 1] + plane[p + 2] * f[i + 2];
        cell[quads++] = (byte) lightCell;
    }

    /**
     * Adds a mesh.
     *
     * @param cos       cosine of the final rotation around the vertical axis
     * @param colors    colors of the mesh's tones: body, dark and accent
     * @param tile      material of the body
     * @param glowing   whether the accent tone glows
     */
    void mesh(Mesh m, float x, float y, float z, float cos, float sin, float scale, float scaleY, int[] colors, int tile, boolean glowing) {
        float[] d = m.data;
        for (int i = 0; i < m.vertices; i++) {
            int k = i * Mesh.STRIDE;
            int tone = Math.round(d[k + 9]);
            boolean glow = glowing && tone == Mesh.ACCENT;
            float px = d[k] * scale;
            float pz = d[k + 2] * scale;
            float nx = d[k + 3];
            float nz = d[k + 5];
            int t = tone == Mesh.BODY ? tile : 0;
            set(i % 4, x + px * cos + pz * sin, y + d[k + 1] * scaleY, z - px * sin + pz * cos, u(t, d[k + 6]), v(t, d[k + 7]),
                    glow ? 0 : nx * cos + nz * sin, glow ? 1 : d[k + 4], glow ? 0 : -nx * sin + nz * cos, shade(colors[tone], glow ? 1 : d[k + 8]));
            if (i % 4 == 3) {
                close(glow ? GLOW : BODY);
            }
        }
    }

    static int shade(int argb, float s) {
        int r = Math.min(255, Math.round((argb >> 16 & 255) * s));
        int g = Math.min(255, Math.round((argb >> 8 & 255) * s));
        int b = Math.min(255, Math.round((argb & 255) * s));
        return argb & 0xFF000000 | r << 16 | g << 8 | b;
    }

    /**
     * Writes all quads that face the viewer.
     *
     * @param dx    offset of the baked origin in render space, where the viewer is at (0, 0, 0)
     * @param light packed light per cell
     * @param pulse brightness of glowing parts
     */
    void emit(VertexConsumer out, float dx, float dy, float dz, int[] light, float pulse) {
        for (int q = 0; q < quads; q++) {
            int p = q * 4;
            // The viewer sits at -d relative to the baked origin.
            if (-(plane[p] * dx + plane[p + 1] * dy + plane[p + 2] * dz) <= plane[p + 3]) {
                continue;
            }
            int c = cell[q];
            int l = c == GLOW ? FULL_LIGHT : light[c];
            for (int k = 0; k < 4; k++) {
                int i = (p + k) * 8;
                out.addVertex(f[i] + dx, f[i + 1] + dy, f[i + 2] + dz, c == GLOW ? shade(color[p + k], pulse) : color[p + k], f[i + 3], f[i + 4],
                        OverlayTexture.NO_OVERLAY, l, f[i + 5], f[i + 6], f[i + 7]);
            }
        }
    }

    /** Like {@link #emit} for a single piece with one light value, a tilt and another size. */
    void emitPiece(VertexConsumer out, float dx, float dy, float dz, int light, float pulse, float scale, int tint) {
        for (int q = 0; q < quads; q++) {
            int p = q * 4;
            if (-(plane[p] * dx + plane[p + 1] * dy + plane[p + 2] * dz) <= plane[p + 3] * scale) {
                continue;
            }
            boolean glow = cell[q] == GLOW;
            for (int k = 0; k < 4; k++) {
                int i = (p + k) * 8;
                int argb = glow ? shade(color[p + k], pulse) : color[p + k];
                out.addVertex(f[i] * scale + dx, f[i + 1] * scale + dy, f[i + 2] * scale + dz, tint == 0 ? argb : tint(argb, tint), f[i + 3], f[i + 4],
                        OverlayTexture.NO_OVERLAY, glow ? FULL_LIGHT : light, f[i + 5], f[i + 6], f[i + 7]);
            }
        }
    }

    /** Mixes a color in; the alpha of the tint is its strength. */
    private static int tint(int argb, int tint) {
        int a = tint >>> 24;
        int r = ((argb >> 16 & 255) * (255 - a) + (tint >> 16 & 255) * a) / 255;
        int g = ((argb >> 8 & 255) * (255 - a) + (tint >> 8 & 255) * a) / 255;
        int b = ((argb & 255) * (255 - a) + (tint & 255) * a) / 255;
        return argb & 0xFF000000 | r << 16 | g << 8 | b;
    }
}
