package dev.ultimatechess.client.world;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.sound.Sounds;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Mode in which a transparent board follows the crosshair until the player puts it down. */
public final class Placement {
    private static final double REACH = 18;
    private final Boards boards;
    private WorldBoard ghost;
    private WorldBoard moved;
    private boolean visible;

    Placement(Boards boards) {
        this.boards = boards;
    }

    public boolean isActive() {
        return ghost != null;
    }

    /** The preview, or null while the player looks at nothing suitable. */
    WorldBoard ghost() {
        return visible ? ghost : null;
    }

    public BoardKind kind() {
        return ghost.kind();
    }

    public float size() {
        return ghost.size();
    }

    public void start(BoardKind kind) {
        start(kind, 0);
    }

    /** @param size edge length in blocks, 0 for the size from the settings */
    public void start(BoardKind kind, float size) {
        moved = null;
        begin(kind, size == 0 ? Chess.settings().boardSize : size, null, BoardLook.current(kind));
    }

    /** Lets the player put an existing board somewhere else. */
    public void move(WorldBoard b) {
        moved = b;
        begin(b.kind(), b.size(), b.yaw(), b.look());
    }

    private void begin(BoardKind kind, float size, Float yaw, BoardLook look) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        boards.stand();
        float facing = Math.round(mc.player.getYRot() / 45) * 45f;
        ghost = new WorldBoard("ghost", kind, mc.player.position(), yaw == null ? facing : yaw, size, look);
        visible = false;
        mc.setScreen(null);
    }

    public void cancel() {
        ghost = null;
        moved = null;
    }

    void update(Vec3 eye, Vec3 look) {
        Minecraft mc = Minecraft.getInstance();
        if (ghost == null || mc.level == null || mc.player == null) {
            return;
        }
        BlockHitResult hit = mc.level.clip(new ClipContext(eye, eye.add(look.scale(REACH)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        Vec3 p = hit.getLocation();
        if (hit.getType() == HitResult.Type.MISS || hit.getDirection() != Direction.UP) {
            // Looking at a wall or into the air: use the ground below that point.
            Vec3 from = hit.getType() == HitResult.Type.MISS ? p : p.add(Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i()).scale(0.3));
            BlockHitResult below = mc.level.clip(new ClipContext(from, from.subtract(0, 12, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
            visible = below.getType() != HitResult.Type.MISS && below.getDirection() == Direction.UP;
            p = below.getLocation();
        } else {
            visible = true;
        }
        if (!mc.options.keyShift.isDown()) {
            p = new Vec3(Math.round(p.x * 2) / 2.0, p.y, Math.round(p.z * 2) / 2.0);
        }
        ghost.place(p, ghost.yaw(), ghost.size());
    }

    /** @return whether the scroll wheel was used */
    boolean scroll(double amount) {
        if (ghost == null || amount == 0) {
            return false;
        }
        int step = amount > 0 ? 1 : -1;
        if (Minecraft.getInstance().options.keySprint.isDown()) {
            float s = ghost.size();
            float next = step > 0 ? s < 3.5f ? s + 0.5f : s + 1 : s <= 3.5f ? s - 0.5f : s - 1;
            ghost.place(ghost.pos(), ghost.yaw(), Math.max(1, Math.min(8, next)));
        } else {
            ghost.place(ghost.pos(), ghost.yaw() + 15 * step, ghost.size());
        }
        Sounds.click();
        return true;
    }

    /** Handles a mouse button while placing. */
    void click(boolean attack) {
        if (attack) {
            cancel();
            return;
        }
        if (!visible) {
            Sounds.ILLEGAL.play();
            return;
        }
        WorldBoard g = ghost;
        if (moved != null) {
            moved.place(g.pos(), g.yaw(), g.size());
            boards.changed(moved);
        } else {
            boards.add(new WorldBoard(java.util.UUID.randomUUID().toString(), g.kind(), g.pos(), g.yaw(), g.size(), g.look()));
        }
        Sounds.SIT.play(g.pos(), 1, 0.8f);
        cancel();
    }
}
