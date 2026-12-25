package dev.ultimatechess.client.mixin;

import dev.ultimatechess.client.Chess;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Moves the view, and only the view, to the seat at a chessboard. */
@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow
    private Vec3 position;

    @Shadow
    protected abstract void setPosition(Vec3 pos);

    @Inject(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setPosition(DDD)V", shift = At.Shift.AFTER))
    private void ultimatechess$sit(Level level, Entity entity, boolean detached, boolean mirrored, float partial, CallbackInfo info) {
        if (Chess.boards().seat().isActive()) {
            setPosition(Chess.boards().seat().camera(position));
        }
    }
}
