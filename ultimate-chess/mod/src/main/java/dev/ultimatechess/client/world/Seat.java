package dev.ultimatechess.client.world;

import dev.ultimatechess.client.sound.Sounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Sitting at a board. Only the player's view moves to the seat; the server still sees the player
 * standing where they were, so nothing about their real position changes.
 */
public final class Seat {
    private static final double GLIDE = 0.55;
    private static final double MAX_DISTANCE = 12;

    private WorldBoard board;
    private int side;
    private double since = -10;
    private Vec3 from = Vec3.ZERO;
    private Vec3 camera = Vec3.ZERO;
    private Vec3 leaving;
    private float fromYaw;
    private float fromPitch;
    private Vec3 lastPosition = Vec3.ZERO;

    public boolean isSeated() {
        return board != null;
    }

    public WorldBoard board() {
        return board;
    }

    public int side() {
        return side;
    }

    void sit(WorldBoard b, int s) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || board == b && side == s) {
            return;
        }
        if (p.position().distanceTo(b.pos()) > MAX_DISTANCE + b.size()) {
            return;
        }
        from = board == null ? mc.gameRenderer.getMainCamera().position() : camera;
        fromYaw = p.getYRot();
        fromPitch = p.getXRot();
        board = b;
        side = s;
        leaving = null;
        since = PieceMotion.now();
        lastPosition = p.position();
        Sounds.SIT.play(b.seat(s), 0.8f, 1);
    }

    void stand() {
        if (board != null) {
            leaving = board.toWorld(0, board.surface(), 0);
            from = camera;
            since = PieceMotion.now();
            board = null;
        }
    }

    boolean isGliding() {
        return board != null && PieceMotion.now() - since < GLIDE;
    }

    void clear() {
        board = null;
        leaving = null;
    }

    void tick(Minecraft mc) {
        if (board == null || mc.player == null) {
            return;
        }
        Options o = mc.options;
        boolean moves = mc.screen == null && (o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown() || o.keyJump.isDown() || o.keyShift.isDown());
        boolean pushed = mc.player.position().distanceToSqr(lastPosition) > 4 || mc.player.hurtTime > 0;
        if (moves && PieceMotion.now() - since > 0.3 || pushed || mc.player.isDeadOrDying()) {
            stand();
        }
    }

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    /** Glides on an arc around the board instead of cutting through it. */
    private static Vec3 arc(Vec3 a, Vec3 b, Vec3 center, double t) {
        double ra = Math.hypot(a.x - center.x, a.z - center.z);
        double rb = Math.hypot(b.x - center.x, b.z - center.z);
        double aa = Math.atan2(a.z - center.z, a.x - center.x);
        double ab = Math.atan2(b.z - center.z, b.x - center.x);
        double d = Math.IEEEremainder(ab - aa, 2 * Math.PI);
        double r = ra + (rb - ra) * t;
        double w = aa + d * t;
        return new Vec3(center.x + r * Math.cos(w), a.y + (b.y - a.y) * t, center.z + r * Math.sin(w));
    }

    /** Where the camera belongs, given where Minecraft wants it. */
    public Vec3 camera(Vec3 normal) {
        double t = smooth((PieceMotion.now() - since) / GLIDE);
        if (board != null) {
            Vec3 center = board.toWorld(0, board.surface(), 0);
            camera = t >= 1 ? board.eye(side) : arc(from, board.eye(side), center, t);
        } else if (leaving != null && t < 1) {
            camera = from.lerp(normal, t);
        } else {
            leaving = null;
            camera = normal;
        }
        return camera;
    }

    public boolean isActive() {
        return board != null || leaving != null;
    }

    /** Turns the player's head to the board while sitting down. */
    void aim(LocalPlayer p) {
        double t = (PieceMotion.now() - since) / GLIDE;
        if (board == null || t > 1.02) {
            return;
        }
        Vec3 d = board.toWorld(0, board.surface(), side == 0 ? board.size() * 0.02 : -board.size() * 0.02).subtract(board.eye(side));
        float yaw = board.seatYaw(side);
        float pitch = (float) Math.toDegrees(-Math.atan2(d.y, Math.hypot(d.x, d.z)));
        float k = (float) smooth(t);
        float y = fromYaw + Mth.wrapDegrees(yaw - fromYaw) * k;
        float x = fromPitch + (pitch - fromPitch) * k;
        p.setYRot(y);
        p.setXRot(x);
        p.yRotO = y;
        p.xRotO = x;
    }
}
