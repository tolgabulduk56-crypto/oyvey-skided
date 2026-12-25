package dev.ultimatechess.client.world;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ultimatechess.client.gfx.QuadBuffer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

/**
 * A flat drawing surface in the world.
 *
 * @param origin top left corner
 * @param right  one layout unit to the right, in blocks
 * @param down   one layout unit down, in blocks
 */
record Billboard(Vec3 origin, Vec3 right, Vec3 down) {
    /** Upright surface above a point that turns towards the viewer. */
    static Billboard facing(Vec3 bottomCenter, Vec3 viewer, float width, float height, float unit) {
        double dx = viewer.x - bottomCenter.x;
        double dz = viewer.z - bottomCenter.z;
        double len = Math.hypot(dx, dz);
        if (len < 1e-4) {
            dx = 1;
            dz = 0;
            len = 1;
        }
        Vec3 r = new Vec3(dz / len * unit, 0, -dx / len * unit);
        Vec3 d = new Vec3(0, -unit, 0);
        return new Billboard(bottomCenter.subtract(r.scale(width / 2)).subtract(d.scale(height)), r, d);
    }

    /** @return position in layout units and distance where a ray meets the surface, or null */
    double[] hit(Vec3 eye, Vec3 look) {
        Vec3 n = right.cross(down);
        double k = look.dot(n);
        if (Math.abs(k) < 1e-9) {
            return null;
        }
        double t = origin.subtract(eye).dot(n) / k;
        if (t <= 0) {
            return null;
        }
        Vec3 p = eye.add(look.scale(t)).subtract(origin);
        return new double[]{p.dot(right) / right.lengthSqr(), p.dot(down) / down.lengthSqr(), t};
    }

    /**
     * Writes interface quads.
     *
     * @param scale pixels per layout unit of the canvas they come from
     * @param tint  color multiplied with all quads
     * @param light packed light for text render types, or -1 for the glowing overlay type
     */
    void emit(QuadBuffer q, VertexConsumer out, Vec3 viewer, float scale, int tint, int light) {
        float ox = (float) (origin.x - viewer.x);
        float oy = (float) (origin.y - viewer.y);
        float oz = (float) (origin.z - viewer.z);
        float k = 1 / scale;
        float rx = (float) right.x * k;
        float ry = (float) right.y * k;
        float rz = (float) right.z * k;
        float bx = (float) down.x * k;
        float by = (float) down.y * k;
        float bz = (float) down.z * k;
        for (int i = 0; i < q.vertices(); i++) {
            float x = q.x(i);
            float y = q.y(i);
            float px = ox + rx * x + bx * y;
            float py = oy + ry * x + by * y;
            float pz = oz + rz * x + bz * y;
            int argb = tint == -1 ? q.color(i) : modulate(q.color(i), tint);
            if (light < 0) {
                out.addVertex(px, py, pz, argb, q.u(i), q.v(i), OverlayTexture.NO_OVERLAY, Baked.FULL_LIGHT, 0, 1, 0);
            } else {
                out.addVertex(px, py, pz).setColor(argb).setUv(q.u(i), q.v(i)).setLight(light);
            }
        }
    }

    private static int modulate(int a, int b) {
        return (a >>> 24) * (b >>> 24) / 255 << 24 | (a >> 16 & 255) * (b >> 16 & 255) / 255 << 16
                | (a >> 8 & 255) * (b >> 8 & 255) / 255 << 8 | (a & 255) * (b & 255) / 255;
    }
}
