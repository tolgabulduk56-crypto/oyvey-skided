package dev.ultimatechess.client.mixin;

import dev.ultimatechess.client.Chess;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gives clicks to a chessboard under the crosshair instead of to the block behind it. */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void ultimatechess$attack(CallbackInfoReturnable<Boolean> info) {
        if (Chess.boards().click(true)) {
            info.setReturnValue(false);
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void ultimatechess$use(CallbackInfo info) {
        if (Chess.boards().click(false)) {
            ((MinecraftAccessor) this).ultimatechess$setRightClickDelay(6);
            info.cancel();
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void ultimatechess$mine(boolean pressed, CallbackInfo info) {
        if (Chess.boards().blocksMining()) {
            info.cancel();
        }
    }
}
