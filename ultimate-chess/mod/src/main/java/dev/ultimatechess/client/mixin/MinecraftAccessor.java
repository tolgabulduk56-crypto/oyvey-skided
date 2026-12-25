package dev.ultimatechess.client.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Minecraft.class)
interface MinecraftAccessor {
    @Accessor("rightClickDelay")
    void ultimatechess$setRightClickDelay(int ticks);
}
