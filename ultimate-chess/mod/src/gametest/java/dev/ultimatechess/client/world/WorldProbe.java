package dev.ultimatechess.client.world;

import dev.ultimatechess.client.Chess;
import java.lang.reflect.Field;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/** Lets the tests aim at boards the way a player does. It lives here to reach the panel's geometry. */
public final class WorldProbe {
    private WorldProbe() {
    }

    /** Place in the world of a point on a board's panel. */
    public static Vec3 panel(WorldBoard b, float x, float y) {
        try {
            Field f = BoardPanel.class.getDeclaredField("frame");
            f.setAccessible(true);
            Billboard s = ((BoardPanel.Frame) f.get(Chess.boards().panel(b))).surface();
            return s.origin().add(s.right().scale(x)).add(s.down().scale(y));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** Turns the player's head to a point. */
    public static void aim(Vec3 target) {
        Seat seat = Chess.boards().seat();
        LocalPlayer p = Minecraft.getInstance().player;
        Vec3 d = target.subtract(seat.isSeated() ? seat.board().eye(seat.side()) : p.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) Math.toDegrees(-Math.atan2(d.y, Math.hypot(d.x, d.z)));
        p.setYRot(yaw);
        p.setXRot(pitch);
        p.yRotO = yaw;
        p.xRotO = pitch;
    }
}
