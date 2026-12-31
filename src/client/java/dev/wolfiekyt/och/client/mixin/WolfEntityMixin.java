package dev.wolfiekyt.och.client.mixin;

import dev.wolfiekyt.och.client.OCHClient;
import net.minecraft.entity.passive.WolfEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WolfEntity.class)
public abstract class WolfEntityMixin {
    @Inject(method = "handleStatus", at = @At("HEAD"))
    private void och$onTamingStatus(byte status, CallbackInfo ci) {
        OCHClient.CONTROLLER.onWolfStatus((WolfEntity) (Object) this, status);
    }
}
