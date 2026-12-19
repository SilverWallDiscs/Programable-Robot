package dev.silverwall.programmablerobot.mixin.client;

import dev.silverwall.programmablerobot.client.StasisPodClient;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adds thermal-visor targets to Minecraft's normal entity outline pass on this client only. */
@Mixin(Entity.class)
public abstract class ThermalVisorGlowMixin {
    @Inject(method = "isCurrentlyGlowing", at = @At("HEAD"), cancellable = true)
    private void programmableRobot$thermalVisorGlow(CallbackInfoReturnable<Boolean> callback) {
        if (StasisPodClient.shouldThermalHighlight((Entity) (Object) this)) {
            callback.setReturnValue(true);
        }
    }
}
