package dev.ultimatechess.gametest.mixin;

import com.mojang.authlib.yggdrasil.YggdrasilMinecraftSessionService;
import java.util.UUID;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The test account does not exist at Mojang, so the tests pretend that the login proof was accepted. */
@Mixin(value = YggdrasilMinecraftSessionService.class, remap = false)
abstract class SessionServiceMixin {
    @Inject(method = "joinServer", at = @At("HEAD"), cancellable = true, remap = false)
    private void accept(UUID profile, String token, String serverId, CallbackInfo info) {
        info.cancel();
    }
}
