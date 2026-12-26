package dev.clienttv.client;

import dev.clienttv.tv.Tv;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Aiming a new or moved TV. The TV follows the crosshair until the player confirms. */
public final class Placement {
	private static final double REACH = 24;
	private static final double FLOATING_DISTANCE = 6;

	/** What is drawn at the crosshair. */
	private final Tv preview = new Tv();
	/** The TV being moved, or null for a new one. */
	private final Tv moved;

	public Placement(Tv moved) {
		this.moved = moved;
		if (moved != null) preview.copyPlacement(moved);
	}

	public Tv preview() {
		return preview;
	}

	public Tv moved() {
		return moved;
	}

	public void resize(double steps) {
		preview.resize(preview.width + steps * Tv.SIZE_STEP);
	}

	/** Returns the placed TV. */
	public Tv confirm() {
		if (moved == null) return preview;
		moved.copyPlacement(preview);
		return moved;
	}

	public void aim(Minecraft client, float partialTick) {
		Player player = client.player;
		if (player == null || client.level == null) return;
		Vec3 eye = player.getEyePosition(partialTick);
		Vec3 look = player.getViewVector(partialTick);
		BlockHitResult hit = client.level.clip(new ClipContext(eye, eye.add(look.scale(REACH)),
				ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
		// Facing the player, by steps of 15 degrees so that a straight TV is easy to get.
		float facing = Math.round((player.getViewYRot(partialTick) + 180) / 15) * 15F;

		if (hit.getType() == HitResult.Type.MISS) {
			preview.mount = Tv.Mount.FLOATING;
			preview.yaw = facing;
			preview.moveTo(eye.add(look.scale(Math.max(FLOATING_DISTANCE, preview.width))));
			return;
		}
		Vec3 point = hit.getLocation();
		Direction side = hit.getDirection();
		if (side == Direction.UP) {
			preview.mount = Tv.Mount.FLOOR;
			preview.yaw = facing;
			preview.moveTo(point.add(0, preview.standHeight() + preview.height() / 2, 0));
		} else if (side == Direction.DOWN) {
			preview.mount = Tv.Mount.FLOATING;
			preview.yaw = facing;
			preview.moveTo(point.subtract(0, preview.border() + preview.height() / 2 + 0.01, 0));
		} else {
			preview.mount = Tv.Mount.WALL;
			preview.yaw = side.toYRot();
			preview.moveTo(point.add(side.getUnitVec3().scale(Tv.DEPTH + 0.01)));
		}
	}

	public Component hint() {
		return Component.translatable("clienttv.placement.hint", String.format(java.util.Locale.ROOT, "%.1f", preview.width));
	}
}
