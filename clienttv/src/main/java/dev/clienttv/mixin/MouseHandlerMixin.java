package dev.clienttv.mixin;

import dev.clienttv.client.ClientTv;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The wheel changes the size of the TV being placed instead of the selected item. */
@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
	@Shadow
	@Final
	private Minecraft minecraft;

	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void clienttv$scroll(long window, double horizontal, double vertical, CallbackInfo info) {
		if (minecraft.screen == null && minecraft.player != null && ClientTv.get().onScroll(vertical)) info.cancel();
	}
}
