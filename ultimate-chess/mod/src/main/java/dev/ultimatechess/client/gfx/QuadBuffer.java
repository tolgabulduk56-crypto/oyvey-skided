package dev.ultimatechess.client.gfx;

import java.util.Arrays;

/** Textured, colored quads in drawing order. */
public final class QuadBuffer {
    private float[] data = new float[4 * 4 * 512];
    private int[] colors = new int[4 * 512];
    private int vertices;

    public void clear() {
        vertices = 0;
    }

    public int vertices() {
        return vertices;
    }

    void vertex(float x, float y, float u, float v, int argb) {
        if (vertices == colors.length) {
            data = Arrays.copyOf(data, data.length * 2);
            colors = Arrays.copyOf(colors, colors.length * 2);
        }
        int i = vertices * 4;
        data[i] = x;
        data[i + 1] = y;
        data[i + 2] = u;
        data[i + 3] = v;
        colors[vertices++] = argb;
    }

    public float x(int i) {
        return data[4 * i];
    }

    public float y(int i) {
        return data[4 * i + 1];
    }

    public float u(int i) {
        return data[4 * i + 2];
    }

    public float v(int i) {
        return data[4 * i + 3];
    }

    public int color(int i) {
        return colors[i];
    }
}
