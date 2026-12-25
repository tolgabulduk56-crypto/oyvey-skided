package dev.ultimatechess.client.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Outline of a turned piece as radius and height. Every element keeps its own normals, so edges
 * between elements stay sharp while curves are shaded smoothly.
 */
public final class Profile {
    private final List<float[][]> parts = new ArrayList<>();
    private final int detail;
    private float r;
    private float h;

    /** @param detail steps per curve */
    public Profile(int detail, float r, float h) {
        this.detail = detail;
        this.r = r;
        this.h = h;
    }

    List<float[][]> parts() {
        return parts;
    }

    public Profile line(float r1, float h1) {
        float dr = r1 - r;
        float dh = h1 - h;
        parts.add(new float[][]{{r, h, dh, -dr}, {r1, h1, dh, -dr}});
        normalise();
        r = r1;
        h = h1;
        return this;
    }

    public Profile curve(float cr, float ch, float r1, float h1) {
        int n = detail;
        float[][] p = new float[n + 1][];
        for (int i = 0; i <= n; i++) {
            float t = i / (float) n;
            float u = 1 - t;
            float dr = 2 * u * (cr - r) + 2 * t * (r1 - cr);
            float dh = 2 * u * (ch - h) + 2 * t * (h1 - ch);
            p[i] = new float[]{u * u * r + 2 * u * t * cr + t * t * r1, u * u * h + 2 * u * t * ch + t * t * h1, dh, -dr};
        }
        parts.add(p);
        normalise();
        r = r1;
        h = h1;
        return this;
    }

    /** Rounded ring that bulges out by the given depth. */
    public Profile bead(float height, float depth) {
        int n = Math.max(2, detail);
        float[][] p = new float[n + 1][];
        for (int i = 0; i <= n; i++) {
            double a = Math.PI * i / n - Math.PI / 2;
            float c = (float) Math.cos(a);
            float s = (float) Math.sin(a);
            p[i] = new float[]{r + depth * c, h + height * (s + 1) / 2, c / depth, s / (height / 2)};
        }
        parts.add(p);
        normalise();
        h += height;
        return this;
    }

    /** Part of a sphere around a center on the axis, from the current height up to the top. */
    public Profile ball(float center, float radius) {
        int n = Math.max(3, detail + 1);
        double start = Math.asin(Math.max(-1, Math.min(1, (h - center) / radius)));
        float[][] p = new float[n + 1][];
        for (int i = 0; i <= n; i++) {
            double a = start + (Math.PI / 2 - start) * i / n;
            p[i] = new float[]{Math.max(0, radius * (float) Math.cos(a)), center + radius * (float) Math.sin(a), (float) Math.cos(a), (float) Math.sin(a)};
        }
        parts.add(p);
        r = 0;
        h = center + radius;
        return this;
    }

    private void normalise() {
        for (float[] v : parts.get(parts.size() - 1)) {
            float l = (float) Math.hypot(v[2], v[3]);
            v[2] /= l;
            v[3] /= l;
        }
    }
}
