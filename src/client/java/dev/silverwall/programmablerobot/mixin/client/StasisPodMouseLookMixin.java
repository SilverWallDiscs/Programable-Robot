package dev.silverwall.programmablerobot.mixin.client;

import dev.silverwall.programmablerobot.client.StasisPodClient;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Redirects vanilla mouse look from the player in the pod to the remote robot.
 * This runs before Entity.turn changes the local player's rotation.
 */
@Mixin(Entity.class)
public abstract class StasisPodMouseLookMixin {
    @Inject(method = "turn(DD)V", at = @At("HEAD"), cancellable = true)
    private void programmableRobot$redirectMouseLookToRobot(
            double cursorDeltaX, double cursorDeltaY, CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        if (!StasisPodClient.isRemoteControl() || client.player != (Object) this
                || client.level == null) return;

        if (!(client.level.getEntity(StasisPodClient.getRemoteRobotId()) instanceof RobotEntity robot)) {
            return;
        }

        // Use the vanilla Entity implementation so sensitivity scaling and pitch
        // clamping remain consistent with normal mouse look.
        robot.turn(cursorDeltaX, cursorDeltaY);
        robot.setYHeadRot(robot.getYRot());
        robot.setYBodyRot(robot.getYRot());
        ci.cancel();
    }
}
