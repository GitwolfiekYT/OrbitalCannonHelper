package dev.wolfiekyt.och.mixin;

import dev.wolfiekyt.och.client.OCHClient;
import net.minecraft.entity.passive.WolfEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Observes vanilla's successful-taming status on the concrete wolf class so
 * Dog Aura can stop bone retries before tame metadata is synchronized.
 */
@Mixin(WolfEntity.class)
public abstract class TameableEntityMixin {
    @Inject(method = "handleStatus", at = @At("HEAD"))
    private void och$onTameStatus(byte status, CallbackInfo ci) {
        if (status == 6 || status == 7) {
            OCHClient.CONTROLLER.onWolfTameStatus((WolfEntity) (Object) this, status);
        }
    }
}
