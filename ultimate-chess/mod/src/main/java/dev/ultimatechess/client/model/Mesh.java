package dev.ultimatechess.client.model;

import java.util.Arrays;

/**
 * Quads with everything the renderer needs per vertex: position, normal, texture position within a
 * material tile (0..1), baked shading and a tone (main material, dark detail or metal).
 */
public final class Mesh {
    public static final int BODY = 0;
    public static final int DARK = 1;
    public static final int ACCENT = 2;
    /** Floats per vertex: x y z nx ny nz u v shade tone. */
    public static final int STRIDE = 10;

    public final float[] data;
    public final int vertices;
    public final float height;

    private Mesh(float[] data, int vertices, float height) {
        this.data = data;
        this.vertices = vertices;
        this.height = height;
    }

    public static final class Builder {
        private float[] data = new float[STRIDE * 4 * 256];
        private int size;
        private int tone = BODY;

        public Builder tone(int t) {
            tone = t;
            return this;
        }

        public void vertex(float x, float y, float z, float nx, float ny, float nz, float u, float v, float shade) {
            if (size + STRIDE > data.length) {
                data = Arrays.copyOf(data, data.length * 2);
            }
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            float k = len < 1e-6f ? 0 : 1 / len;
            float[] v0 = {x, y, z, nx * k, ny * k, nz * k, u, v, shade, tone};
            System.arraycopy(v0, 0, data, size, STRIDE);
            size += STRIDE;
        }

        /** Flat quad; the corners run counter-clockwise when seen from outside. */
        public void quad(float[] a, float[] b, float[] c, float[] d, float shade) {
            float ux = c[0] - a[0];
            float uy = c[1] - a[1];
            float uz = c[2] - a[2];
            float vx = d[0] - b[0];
            float vy = d[1] - b[1];
            float vz = d[2] - b[2];
            float nx = uy * vz - uz * vy;
            float ny = uz * vx - ux * vz;
            float nz = ux * vy - uy * vx;
            float[][] p = {a, b, c, d};
            boolean flat = Math.abs(ny) > Math.abs(nx) + Math.abs(nz);
            for (float[] q : p) {
                float s = Math.abs(nx) > Math.abs(nz) ? q[2] : q[0];
                vertex(q[0], q[1], q[2], nx, ny, nz, frac(q[0] * (flat ? 0.8f : 0) + (flat ? 0 : s * 0.8f) + 0.5f), frac((flat ? q[2] : q[1]) * 0.55f + (flat ? 0.5f : 0)), shade);
            }
        }

        private static float frac(float f) {
            return Math.max(0, Math.min(1, f));
        }

        public void box(float x0, float y0, float z0, float x1, float y1, float z1, float shade) {
            float[][] c = new float[8][];
            for (int i = 0; i < 8; i++) {
                c[i] = new float[]{(i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1};
            }
            quad(c[2], c[6], c[7], c[3], shade);
            quad(c[0], c[1], c[5], c[4], shade * 0.85f);
            quad(c[0], c[2], c[3], c[1], shade);
            quad(c[4], c[5], c[7], c[6], shade);
            quad(c[0], c[4], c[6], c[2], shade);
            quad(c[1], c[3], c[7], c[5], shade);
        }

        /** Changes the radius and height of a ring depending on the angle. */
        public interface Shape {
            float radius(float r, float h, float angle);

            default float height(float r, float h, float angle) {
                return h;
            }
        }

        /** Revolves a profile around the vertical axis. */
        public void lathe(Profile profile, int segments, Shape shape) {
            for (float[][] part : profile.parts()) {
                for (int i = 0; i + 1 < part.length; i++) {
                    float[] a = part[i];
                    float[] b = part[i + 1];
                    if (a[0] < 1e-4f && b[0] < 1e-4f) {
                        continue;
                    }
                    for (int s = 0; s < segments; s++) {
                        float t0 = (float) (2 * Math.PI * s / segments);
                        float t1 = (float) (2 * Math.PI * (s + 1) / segments);
                        ring(a, t0, shape);
                        ring(a, t1, shape);
                        ring(b, t1, shape);
                        ring(b, t0, shape);
                    }
                }
            }
        }

        private void ring(float[] p, float angle, Shape shape) {
            float r = shape == null ? p[0] : shape.radius(p[0], p[1], angle);
            float h = shape == null ? p[1] : shape.height(p[0], p[1], angle);
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle);
            float u = Math.abs(1 - angle / (float) Math.PI);
            float shade = Math.min(1, 0.72f + h * 2.2f) * (p[3] < -0.3f ? 0.82f : 1);
            vertex(r * cos, h, -r * sin, p[2] * cos, p[3], -p[2] * sin, u, Math.min(1, p[1] * 0.55f), shade);
        }

        /** One cross-section of a {@link #tube}: center, direction, half height and half width. */
        public record Section(float x, float y, float dirX, float dirY, float up, float down, float width) {
        }

        /** Skins elliptical cross-sections that lie in planes perpendicular to the x/y plane. */
        public void tube(Section[] sections, int around, boolean closeStart, boolean closeEnd) {
            int n = sections.length;
            float[][][] p = new float[n][around + 1][];
            for (int i = 0; i < n; i++) {
                Section s = sections[i];
                float len = (float) Math.hypot(s.dirX, s.dirY);
                float ux = -s.dirY / len;
                float uy = s.dirX / len;
                for (int j = 0; j <= around; j++) {
                    double t = 2 * Math.PI * j / around;
                    float c = (float) Math.cos(t);
                    float w = (float) Math.sin(t);
                    // A slightly squared ellipse reads better than a round one.
                    float k = (float) Math.pow(Math.pow(Math.abs(c), 2.4) + Math.pow(Math.abs(w), 2.4), -1 / 2.4);
                    float e = c * k * (c > 0 ? s.up : s.down);
                    p[i][j] = new float[]{s.x + ux * e, s.y + uy * e, w * k * s.width};
                }
            }
            float[][][] normals = new float[n][around + 1][3];
            for (int i = 0; i < n; i++) {
                for (int j = 0; j <= around; j++) {
                    float[] l = p[Math.max(0, i - 1)][j];
                    float[] r = p[Math.min(n - 1, i + 1)][j];
                    float[] d = p[i][(j + around - 1) % around];
                    float[] u = p[i][(j + 1) % around];
                    float ax = r[0] - l[0];
                    float ay = r[1] - l[1];
                    float az = r[2] - l[2];
                    float bx = u[0] - d[0];
                    float by = u[1] - d[1];
                    float bz = u[2] - d[2];
                    normals[i][j] = new float[]{by * az - bz * ay, bz * ax - bx * az, bx * ay - by * ax};
                }
            }
            for (int i = 0; i + 1 < n; i++) {
                for (int j = 0; j < around; j++) {
                    tubeVertex(p, normals, i, j);
                    tubeVertex(p, normals, i, j + 1);
                    tubeVertex(p, normals, i + 1, j + 1);
                    tubeVertex(p, normals, i + 1, j);
                }
            }
            if (closeStart) {
                cap(p[0], sections[0], -1);
            }
            if (closeEnd) {
                cap(p[n - 1], sections[n - 1], 1);
            }
        }

        private void tubeVertex(float[][][] p, float[][][] n, int i, int j) {
            float[] v = p[i][j];
            float[] m = n[i][j];
            vertex(v[0], v[1], v[2], m[0], m[1], m[2], Math.max(0, Math.min(1, v[0] + 0.5f)), Math.min(1, v[1] * 0.55f), m[1] < -0.4f * Math.hypot(m[0], Math.hypot(m[1], m[2])) ? 0.85f : 1);
        }

        private void cap(float[][] ring, Section s, int sign) {
            int around = ring.length - 1;
            for (int j = 0; j < around; j += 2) {
                float[][] q = {{s.x, s.y, 0}, ring[j], ring[j + 1], ring[(j + 2) % around]};
                for (int k = 0; k < 4; k++) {
                    float[] v = q[sign > 0 ? k : 3 - k == 3 ? 0 : 4 - k];
                    vertex(v[0], v[1], v[2], s.dirX * sign, s.dirY * sign, 0, 0.5f, 0.5f, 1);
                }
            }
        }

        public Mesh build() {
            float top = 0;
            for (int i = 1; i < size; i += STRIDE) {
                top = Math.max(top, data[i]);
            }
            return new Mesh(Arrays.copyOf(data, size), size / STRIDE, top);
        }
    }
}
