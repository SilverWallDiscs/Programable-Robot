package dev.silverwall.programmablerobot.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.silverwall.programmablerobot.client.StasisPodClient;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Redirects the one vanilla mouse-look call made by MouseHandler.turnPlayer.
 *
 * Wrapping this call keeps Minecraft's own sensitivity, smoothing and input
 * scaling, but prevents those deltas from rotating the player inside the pod.
 */
@Mixin(MouseHandler.class)
public abstract class StasisPodMouseMixin {
    @WrapOperation(
            method = "turnPlayer(D)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"
            )
    )
    private void programmableRobot$redirectMouseLook(
            LocalPlayer player,
            double deltaYaw,
            double deltaPitch,
            Operation<Void> original
    ) {
        Minecraft client = Minecraft.getInstance();
        if (!StasisPodClient.isRemoteControl() || client.player != player) {
            original.call(player, deltaYaw, deltaPitch);
            return;
        }

        // Do not fall back to the player rotation while controlling remotely:
        // a missing robot should never make the pod occupant start looking around.
        if (client.level == null
                || !(client.level.getEntity(StasisPodClient.getRemoteRobotId()) instanceof RobotEntity robot)) {
            return;
        }

        // These deltas have already passed through vanilla mouse sensitivity and
        // smoothing. Apply them to the actual camera entity, not the pod occupant.
        robot.turn(deltaYaw, deltaPitch);
        robot.setYHeadRot(robot.getYRot());
        robot.setYBodyRot(robot.getYRot());
    }
}
