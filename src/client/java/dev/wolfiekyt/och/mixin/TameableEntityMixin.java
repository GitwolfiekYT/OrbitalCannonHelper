package dev.wolfiekyt.och.mixin;

import dev.wolfiekyt.och.client.OCHClient;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.passive.WolfEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Observes vanilla's successful-taming status so Dog Aura can stop bone retries
 * before the updated tame flag arrives in entity metadata.
 */
@Mixin(TameableEntity.class)
public abstract class TameableEntityMixin {
    @Inject(method = "handleStatus", at = @At("HEAD"))
    private void och$onTameStatus(byte status, CallbackInfo ci) {
        if (status == 7 && (Object) this instanceof WolfEntity wolf) {
            OCHClient.CONTROLLER.onWolfTameSuccess(wolf);
        }
    }
}
