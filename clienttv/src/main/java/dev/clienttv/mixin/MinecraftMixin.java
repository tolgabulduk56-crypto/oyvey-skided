package dev.clienttv.mixin;

import dev.clienttv.client.ClientTv;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Clicks meant for a TV stop here, before the game tells the server anything. */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void clienttv$use(CallbackInfo info) {
		if (ClientTv.get().onUse((Minecraft) (Object) this)) info.cancel();
	}

	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void clienttv$attack(CallbackInfoReturnable<Boolean> info) {
		if (ClientTv.get().onAttack((Minecraft) (Object) this)) info.setReturnValue(false);
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void clienttv$continueAttack(boolean attacking, CallbackInfo info) {
		if (attacking && ClientTv.get().onAttack((Minecraft) (Object) this)) info.cancel();
	}
}
