package dev.ultimatechess.client.mixin;

import dev.ultimatechess.client.Chess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Turns and resizes a board with the wheel while it is being placed. */
@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void ultimatechess$scroll(long window, double horizontal, double vertical, CallbackInfo info) {
        Minecraft mc = Minecraft.getInstance();
        if (window == mc.getWindow().handle() && mc.screen == null && Chess.boards().scroll(vertical)) {
            info.cancel();
        }
    }
}
