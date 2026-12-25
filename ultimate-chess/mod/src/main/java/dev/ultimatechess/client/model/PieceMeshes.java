package dev.ultimatechess.client.model;

import dev.ultimatechess.client.model.Mesh.Builder;
import dev.ultimatechess.client.model.Mesh.Builder.Section;
import dev.ultimatechess.core.chess.Position;

/**
 * Builds the pieces. One unit is the side of a square; pieces stand on y = 0 and knights look
 * towards positive x. Three levels of detail keep distant boards cheap.
 */
public final class PieceMeshes {
    public static final int NEAR = 0;
    public static final int MEDIUM = 1;
    public static final int FAR = 2;

    private static final int[] SEGMENTS = {24, 14, 8};
    private static final int[] DETAIL = {5, 3, 2};
    private static final Mesh[] CACHE = new Mesh[3 * 7 * 3];

    private PieceMeshes() {
    }

    /** @param type piece type from pawn (1) to king (6) */
    public static Mesh get(PieceStyle style, int type, int lod) {
        int i = (style.ordinal() * 7 + type) * 3 + lod;
        Mesh m = CACHE[i];
        if (m == null) {
            Builder b = new Builder();
            switch (style) {
                case STAUNTON -> staunton(b, type, lod);
                case MODERN -> modern(b, type, lod);
                case BLOCKY -> blocky(b, type);
            }
            m = b.build();
            CACHE[i] = m;
        }
        return m;
    }

    /** Foot with a step and a bead, ending at 0.74 of its radius. */
    private static Profile base(int lod, float r) {
        Profile p = new Profile(DETAIL[lod], r * 0.96f, 0).line(r, 0.015f).line(r, 0.07f).curve(r, 0.115f, r * 0.88f, 0.12f);
        return p.bead(0.055f, 0.02f).line(r * 0.76f, 0.185f);
    }

    private static void staunton(Builder b, int type, int lod) {
        int seg = SEGMENTS[lod];
        switch (type) {
            case Position.PAWN -> {
                Profile p = base(lod, 0.27f).curve(0.11f, 0.27f, 0.088f, 0.5f).line(0.15f, 0.515f).bead(0.04f, 0.022f).line(0.085f, 0.575f);
                p.ball(0.7f, 0.15f);
                b.lathe(p, seg, null);
            }
            case Position.ROOK -> rook(b, base(lod, 0.32f).curve(0.17f, 0.33f, 0.172f, 0.58f).line(0.225f, 0.61f).bead(0.045f, 0.02f)
                    .line(0.2f, 0.665f).curve(0.205f, 0.7f, 0.248f, 0.72f).line(0.252f, 0.83f), 0.252f, 0.172f, 0.83f, 0.95f, lod, 6);
            case Position.KNIGHT -> knight(b, lod);
            case Position.BISHOP -> {
                Profile p = base(lod, 0.305f).curve(0.105f, 0.33f, 0.088f, 0.68f).line(0.165f, 0.695f).bead(0.04f, 0.02f).line(0.125f, 0.745f)
                        .bead(0.03f, 0.015f).line(0.09f, 0.785f).curve(0.2f, 0.87f, 0.135f, 1.0f).curve(0.1f, 1.07f, 0.035f, 1.115f);
                p.ball(1.15f, 0.048f);
                b.lathe(p, seg, null);
                slit(b, lod);
            }
            case Position.QUEEN -> {
                Profile p = base(lod, 0.345f).curve(0.115f, 0.38f, 0.1f, 0.88f).line(0.19f, 0.895f).bead(0.045f, 0.022f).line(0.145f, 0.95f)
                        .bead(0.035f, 0.016f).line(0.105f, 1.0f).curve(0.115f, 1.15f, 0.2f, 1.275f);
                b.lathe(p, seg, null);
                Profile rim = new Profile(DETAIL[lod], 0.2f, 1.275f).line(0.222f, 1.345f).line(0.18f, 1.325f).line(0.15f, 1.27f);
                b.lathe(rim, lod == FAR ? seg : 32, new Builder.Shape() {
                    @Override
                    public float radius(float r, float h, float a) {
                        return r;
                    }

                    @Override
                    public float height(float r, float h, float a) {
                        return h < 1.3f || lod == FAR ? h : h - 0.045f * (float) Math.pow(Math.abs(Math.sin(4 * a)), 0.8);
                    }
                });
                Profile top = new Profile(DETAIL[lod], 0.155f, 1.27f).curve(0.13f, 1.36f, 0.035f, 1.385f);
                top.ball(1.42f, 0.05f);
                b.lathe(top, seg, null);
            }
            default -> {
                Profile p = base(lod, 0.36f).curve(0.125f, 0.42f, 0.11f, 0.96f).line(0.2f, 0.975f).bead(0.045f, 0.022f).line(0.155f, 1.03f)
                        .bead(0.035f, 0.016f).line(0.115f, 1.08f).curve(0.12f, 1.22f, 0.205f, 1.36f).line(0.212f, 1.385f).line(0.195f, 1.4f)
                        .curve(0.15f, 1.455f, 0.05f, 1.47f).line(0.042f, 1.5f);
                p.line(0, 1.5f);
                b.lathe(p, seg, null);
                cross(b, 1.49f, 0.21f, 0.085f, 0.032f);
            }
        }
    }

    /** Cross pattée with flared arms, facing the players. */
    private static void cross(Builder b, float y, float size, float arm, float half) {
        float c = y + size * 0.52f;
        float w = 0.021f;
        float e = 0.04f;
        plate(b, half, new float[][]{{-e, y}, {-w, c}, {w, c}, {e, y}});
        plate(b, half, new float[][]{{-w, c}, {-e, y + size}, {e, y + size}, {w, c}});
        plate(b, half, new float[][]{{-arm, c - e}, {-arm, c + e}, {0, c + w}, {0, c - w}});
        plate(b, half, new float[][]{{0, c - w}, {0, c + w}, {arm, c + e}, {arm, c - e}});
    }

    /** Extrudes a convex quad given in the x/y plane (clockwise) along z. */
    private static void plate(Builder b, float half, float[][] p) {
        float[][] f = new float[4][];
        float[][] k = new float[4][];
        for (int i = 0; i < 4; i++) {
            f[i] = new float[]{p[i][0], p[i][1], half};
            k[i] = new float[]{p[i][0], p[i][1], -half};
        }
        b.quad(f[3], f[2], f[1], f[0], 1);
        b.quad(k[0], k[1], k[2], k[3], 1);
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            b.quad(k[i], f[i], f[j], k[j], 0.95f);
        }
    }

    /** Tower with battlements on top of a turned body. */
    private static void rook(Builder b, Profile body, float outer, float inner, float floor, float top, int lod, int merlons) {
        b.lathe(body, SEGMENTS[lod], null);
        int per = lod == NEAR ? 4 : 2;
        int n = merlons * per;
        float bottom = floor - 0.02f;
        for (int s = 0; s < n; s++) {
            boolean solid = s % per < (per == 4 ? 3 : 1);
            float a0 = (float) (2 * Math.PI * s / n);
            float a1 = (float) (2 * Math.PI * (s + 1) / n);
            float h = solid ? top : floor;
            float[] o0 = at(outer, bottom, a0);
            float[] o1 = at(outer, bottom, a1);
            float[] t0 = at(outer, h, a0);
            float[] t1 = at(outer, h, a1);
            float[] i0 = at(inner, h, a0);
            float[] i1 = at(inner, h, a1);
            b.quad(o0, o1, t1, t0, 1);
            b.quad(t0, t1, i1, i0, 1);
            b.quad(i0, i1, at(inner, bottom, a1), at(inner, bottom, a0), 0.8f);
            boolean next = (s + 1) % n % per < (per == 4 ? 3 : 1);
            if (solid != next) {
                float[] lo = at(outer, floor, a1);
                float[] li = at(inner, floor, a1);
                float[] ho = at(outer, top, a1);
                float[] hi = at(inner, top, a1);
                if (solid) {
                    b.quad(lo, li, hi, ho, 0.9f);
                } else {
                    b.quad(lo, ho, hi, li, 0.9f);
                }
            }
        }
        b.lathe(new Profile(1, inner, bottom).line(0, bottom), Math.max(8, SEGMENTS[lod] / 2), null);
    }

    private static float[] at(float r, float h, float angle) {
        return new float[]{r * (float) Math.cos(angle), h, -r * (float) Math.sin(angle)};
    }

    /** The slanted cut in the bishop's mitre: a dark band that follows the head on one side. */
    private static void slit(Builder b, int lod) {
        if (lod == FAR) {
            return;
        }
        b.tone(Mesh.DARK);
        int n = lod == NEAR ? 14 : 8;
        float[][] low = new float[n + 1][];
        float[][] high = new float[n + 1][];
        for (int i = 0; i <= n; i++) {
            double t = Math.toRadians(-68 + 136.0 * i / n);
            // Center line of the cut in a plane that rises outwards.
            float c = (float) Math.cos(t);
            float y = 0.86f + 0.135f * c;
            float r = headRadius(y);
            low[i] = new float[]{(r + 0.004f) * c, y, (r + 0.004f) * (float) Math.sin(t)};
            float y2 = y + 0.026f;
            float r2 = headRadius(y2);
            high[i] = new float[]{(r2 + 0.004f) * c, y2, (r2 + 0.004f) * (float) Math.sin(t)};
        }
        for (int i = 0; i < n; i++) {
            b.quad(low[i + 1], low[i], high[i], high[i + 1], 1);
        }
        b.tone(Mesh.BODY);
    }

    /** Radius of the Staunton bishop's head at a height, taken from the two curves of its profile. */
    private static float headRadius(float y) {
        float[][] c = y < 1 ? new float[][]{{0.09f, 0.785f}, {0.2f, 0.87f}, {0.135f, 1.0f}} : new float[][]{{0.135f, 1.0f}, {0.1f, 1.07f}, {0.035f, 1.115f}};
        float lo = 0;
        float hi = 1;
        for (int i = 0; i < 18; i++) {
            float t = (lo + hi) / 2;
            float h = (1 - t) * (1 - t) * c[0][1] + 2 * t * (1 - t) * c[1][1] + t * t * c[2][1];
            if (h < y) {
                lo = t;
            } else {
                hi = t;
            }
        }
        return (1 - lo) * (1 - lo) * c[0][0] + 2 * lo * (1 - lo) * c[1][0] + lo * lo * c[2][0];
    }

    private static void knight(Builder b, int lod) {
        Profile p = base(lod, 0.32f).curve(0.225f, 0.2f, 0.215f, 0.25f).line(0.2f, 0.262f).line(0, 0.262f);
        b.lathe(p, SEGMENTS[lod], null);
        int around = lod == NEAR ? 14 : lod == MEDIUM ? 10 : 6;
        Section[] body = {
                new Section(-0.005f, 0.25f, 0, 1, 0.195f, 0.19f, 0.165f),
                new Section(-0.02f, 0.36f, -0.12f, 1, 0.18f, 0.19f, 0.15f),
                new Section(-0.045f, 0.48f, -0.1f, 1, 0.165f, 0.165f, 0.135f),
                new Section(-0.05f, 0.6f, 0.08f, 1, 0.155f, 0.14f, 0.12f),
                new Section(-0.025f, 0.72f, 0.35f, 1, 0.145f, 0.12f, 0.112f),
                new Section(0.02f, 0.815f, 0.75f, 0.9f, 0.13f, 0.115f, 0.108f),
                new Section(0.075f, 0.855f, 1, 0.2f, 0.115f, 0.12f, 0.106f),
                new Section(0.135f, 0.84f, 1, -0.45f, 0.102f, 0.125f, 0.1f),
                new Section(0.195f, 0.795f, 0.9f, -0.75f, 0.088f, 0.105f, 0.086f),
                new Section(0.255f, 0.735f, 0.85f, -0.85f, 0.074f, 0.078f, 0.07f),
                new Section(0.31f, 0.675f, 0.85f, -0.8f, 0.068f, 0.066f, 0.064f),
                new Section(0.345f, 0.64f, 0.9f, -0.7f, 0.058f, 0.058f, 0.056f),
                new Section(0.365f, 0.625f, 1, -0.65f, 0.034f, 0.036f, 0.034f)
        };
        b.tube(body, around, false, true);
        // Ears
        for (int side = -1; side <= 1; side += 2) {
            ear(b, 0.045f, 0.93f, side * 0.055f);
        }
        if (lod != FAR) {
            mane(b);
            b.tone(Mesh.DARK);
            for (int side = -1; side <= 1; side += 2) {
                eye(b, 0.165f, 0.862f, side * 0.0925f, 0.021f, side);
                eye(b, 0.335f, 0.668f, side * 0.0535f, 0.011f, side);
            }
            b.tone(Mesh.BODY);
        }
    }

    private static void ear(Builder b, float x, float y, float z) {
        float[] tip = {x - 0.01f, y + 0.115f, z};
        float[] front = {x + 0.045f, y, z};
        float[] back = {x - 0.045f, y - 0.005f, z};
        float[] in = {x, y, z - 0.028f};
        float[] out = {x, y, z + 0.028f};
        b.quad(front, tip, tip, out, 1);
        b.quad(in, tip, tip, front, 1);
        b.quad(back, tip, tip, in, 1);
        b.quad(out, tip, tip, back, 1);
        b.quad(front, in, tip, tip, 1);
        b.quad(front, tip, tip, in, 1);
    }

    private static void eye(Builder b, float x, float y, float z, float r, int side) {
        float[][] p = new float[8][];
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * i / 4 * side;
            p[i] = new float[]{x + r * (float) Math.cos(a), y + r * (float) Math.sin(a), z + side * 0.006f};
        }
        b.quad(p[0], p[1], p[2], p[3], 1);
        b.quad(p[0], p[3], p[4], p[7], 1);
        b.quad(p[7], p[4], p[5], p[6], 1);
    }

    /** Ridge of hair along the back of the neck, cut into tufts. */
    private static void mane(Builder b) {
        float[][] spine = {{0.06f, 0.965f}, {-0.03f, 0.955f}, {-0.105f, 0.89f}, {-0.16f, 0.795f}, {-0.193f, 0.69f}, {-0.205f, 0.58f}, {-0.208f, 0.47f}, {-0.21f, 0.36f}};
        float w = 0.034f;
        for (int i = 0; i + 1 < spine.length; i++) {
            float[] a = spine[i];
            float[] c = spine[i + 1];
            float dx = c[0] - a[0];
            float dy = c[1] - a[1];
            float len = (float) Math.hypot(dx, dy);
            float nx = dy / len;
            float ny = -dx / len;
            float[] t0 = {a[0] + nx * 0.018f, a[1] + ny * 0.018f};
            float[] t1 = {c[0] + nx * 0.052f, c[1] + ny * 0.052f};
            float[] b0 = {a[0] - nx * 0.05f, a[1] - ny * 0.05f};
            float[] b1 = {c[0] - nx * 0.05f, c[1] - ny * 0.05f};
            float[][] f = {{b0[0], b0[1], w * 1.4f}, {b1[0], b1[1], w * 1.4f}, {t1[0], t1[1], w * 0.6f}, {t0[0], t0[1], w * 0.6f}};
            float[][] k = {{b0[0], b0[1], -w * 1.4f}, {b1[0], b1[1], -w * 1.4f}, {t1[0], t1[1], -w * 0.6f}, {t0[0], t0[1], -w * 0.6f}};
            b.quad(f[3], f[2], f[1], f[0], 0.95f);
            b.quad(k[0], k[1], k[2], k[3], 0.95f);
            b.quad(k[3], k[2], f[2], f[3], 1);
            b.quad(f[2], k[2], k[1], f[1], 0.8f);
        }
    }

    private static void modern(Builder b, int type, int lod) {
        int seg = SEGMENTS[lod];
        int d = DETAIL[lod];
        switch (type) {
            case Position.PAWN -> {
                Profile p = new Profile(d, 0.24f, 0).line(0.25f, 0.02f).line(0.25f, 0.06f).curve(0.13f, 0.16f, 0.09f, 0.46f);
                p.ball(0.6f, 0.17f);
                b.lathe(p, seg, null);
            }
            case Position.ROOK -> rook(b, new Profile(d, 0.29f, 0).line(0.3f, 0.02f).line(0.3f, 0.07f).curve(0.2f, 0.16f, 0.2f, 0.6f).line(0.25f, 0.7f).line(0.25f, 0.8f),
                    0.25f, 0.15f, 0.8f, 0.92f, lod, 4);
            case Position.KNIGHT -> {
                b.lathe(new Profile(d, 0.29f, 0).line(0.3f, 0.02f).line(0.3f, 0.07f).curve(0.22f, 0.12f, 0.2f, 0.2f).line(0, 0.2f), seg, null);
                float h = 0.1f;
                plate(b, h, new float[][]{{-0.17f, 0.19f}, {-0.2f, 0.72f}, {0.03f, 0.66f}, {0.15f, 0.19f}});
                plate(b, h, new float[][]{{-0.2f, 0.72f}, {-0.09f, 1.02f}, {0.06f, 0.93f}, {0.03f, 0.66f}});
                plate(b, h * 0.94f, new float[][]{{0.03f, 0.62f}, {0.0f, 0.95f}, {0.33f, 0.74f}, {0.28f, 0.58f}});
            }
            case Position.BISHOP -> {
                Profile p = new Profile(d, 0.28f, 0).line(0.29f, 0.02f).line(0.29f, 0.07f).curve(0.13f, 0.2f, 0.09f, 0.7f).curve(0.2f, 0.84f, 0.1f, 1.02f).curve(0.06f, 1.1f, 0, 1.14f);
                b.lathe(p, seg, null);
            }
            case Position.QUEEN -> {
                Profile p = new Profile(d, 0.31f, 0).line(0.32f, 0.02f).line(0.32f, 0.07f).curve(0.14f, 0.24f, 0.1f, 0.95f).curve(0.12f, 1.12f, 0.22f, 1.24f).line(0.13f, 1.22f);
                p.ball(1.27f, 0.11f);
                b.lathe(p, seg, null);
            }
            default -> {
                Profile p = new Profile(d, 0.33f, 0).line(0.34f, 0.02f).line(0.34f, 0.07f).curve(0.15f, 0.26f, 0.11f, 1.02f).curve(0.13f, 1.18f, 0.22f, 1.32f).line(0, 1.34f);
                b.lathe(p, seg, null);
                b.box(-0.032f, 1.33f, -0.032f, 0.032f, 1.58f, 0.032f, 1);
                b.box(-0.1f, 1.43f, -0.032f, 0.1f, 1.495f, 0.032f, 1);
            }
        }
    }

    /** Boxes on a grid of sixteenths, in the spirit of the game. */
    private static void blocky(Builder b, int type) {
        int[][] boxes = switch (type) {
            case Position.PAWN -> new int[][]{{4, 0, 4, 12, 2, 12}, {5, 2, 5, 11, 4, 11}, {6, 4, 6, 10, 8, 10}, {5, 8, 5, 11, 13, 11}};
            case Position.ROOK -> new int[][]{{3, 0, 3, 13, 2, 13}, {4, 2, 4, 12, 4, 12}, {5, 4, 5, 11, 11, 11}, {4, 11, 4, 12, 13, 12},
                    {4, 13, 4, 6, 15, 6}, {10, 13, 4, 12, 15, 6}, {4, 13, 10, 6, 15, 12}, {10, 13, 10, 12, 15, 12}};
            case Position.KNIGHT -> new int[][]{{3, 0, 3, 13, 2, 13}, {4, 2, 4, 12, 4, 12}, {4, 4, 6, 10, 9, 10}, {3, 9, 6, 10, 15, 10}, {10, 9, 6, 14, 13, 10}, {5, 15, 6, 7, 17, 7}, {5, 15, 9, 7, 17, 10}};
            case Position.BISHOP -> new int[][]{{3, 0, 3, 13, 2, 13}, {4, 2, 4, 12, 4, 12}, {6, 4, 6, 10, 11, 10}, {5, 11, 5, 11, 12, 11}, {5, 13, 5, 11, 16, 11}, {6, 12, 6, 10, 13, 10}, {6, 16, 6, 10, 18, 10}, {7, 18, 7, 9, 20, 9}};
            case Position.QUEEN -> new int[][]{{3, 0, 3, 13, 2, 13}, {4, 2, 4, 12, 4, 12}, {6, 4, 6, 10, 14, 10}, {5, 14, 5, 11, 16, 11}, {4, 16, 4, 12, 18, 12},
                    {4, 18, 4, 6, 20, 6}, {10, 18, 4, 12, 20, 6}, {4, 18, 10, 6, 20, 12}, {10, 18, 10, 12, 20, 12}, {7, 18, 7, 9, 22, 9}};
            default -> new int[][]{{3, 0, 3, 13, 2, 13}, {4, 2, 4, 12, 4, 12}, {6, 4, 6, 10, 15, 10}, {5, 15, 5, 11, 17, 11}, {4, 17, 4, 12, 20, 12}, {7, 20, 7, 9, 26, 9}, {5, 22, 7, 11, 24, 9}};
        };
        for (int[] q : boxes) {
            b.box(q[0] / 16f - 0.5f, q[1] / 16f, q[2] / 16f - 0.5f, q[3] / 16f - 0.5f, q[4] / 16f, q[5] / 16f - 0.5f, q[1] == 0 ? 0.88f : 1);
        }
        if (type == Position.KNIGHT) {
            b.tone(Mesh.DARK);
            for (int side = -1; side <= 1; side += 2) {
                float z = side * (2 / 16f + 0.002f);
                float[][] p = {{0.06f, 0.72f, z}, {0.12f, 0.72f, z}, {0.12f, 0.78f, z}, {0.06f, 0.78f, z}};
                if (side > 0) {
                    b.quad(p[0], p[1], p[2], p[3], 1);
                } else {
                    b.quad(p[3], p[2], p[1], p[0], 1);
                }
            }
            b.tone(Mesh.BODY);
        }
    }
}
