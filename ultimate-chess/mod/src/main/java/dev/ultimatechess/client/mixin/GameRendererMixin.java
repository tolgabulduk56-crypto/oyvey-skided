package dev.ultimatechess.client.mixin;

import dev.ultimatechess.client.Chess;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;

/** Hides the player's hand while sitting at a board, where it would cover the pieces. */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @WrapWithCondition(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/player/LocalPlayer;I)V"))
    private boolean ultimatechess$hand(ItemInHandRenderer renderer, float partial, com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.SubmitNodeCollector nodes, net.minecraft.client.player.LocalPlayer player, int light) {
        return !Chess.boards().seat().isSeated();
    }
}
