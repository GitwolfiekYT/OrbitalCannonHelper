package dev.wolfiekyt.och.mixin;

import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Accesses Minecraft's private vanilla right-click handler without reimplementing it.
 */
@Mixin(MinecraftClient.class)
public interface MinecraftClientAccessor {
    @Invoker("doItemUse")
    void och$invokeDoItemUse();

    @Accessor("itemUseCooldown")
    int och$getItemUseCooldown();
}
