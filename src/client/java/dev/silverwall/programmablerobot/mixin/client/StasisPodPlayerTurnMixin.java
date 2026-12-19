package dev.silverwall.programmablerobot.mixin.client;

import dev.silverwall.programmablerobot.client.StasisPodClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mirrors Freecam's player-turn guard: while inside the pod, any vanilla
 * Entity.turn call on the local occupant is blocked. Mouse input is routed
 * separately to the remote RobotEntity by StasisPodMouseMixin.
 */
@Mixin(Entity.class)
public abstract class StasisPodPlayerTurnMixin {
    @Inject(method = "turn(DD)V", at = @At("HEAD"), cancellable = true)
    private void programmableRobot$lockPodOccupantLook(
            double deltaYaw,
            double deltaPitch,
            CallbackInfo ci
    ) {
        if ((Object) this == Minecraft.getInstance().player && StasisPodClient.isPodSession()) {
            ci.cancel();
        }
    }
}
