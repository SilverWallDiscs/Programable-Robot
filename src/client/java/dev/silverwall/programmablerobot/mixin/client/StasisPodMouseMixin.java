package dev.silverwall.programmablerobot.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.silverwall.programmablerobot.client.StasisPodClient;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Redirects the actual vanilla mouse-look call. During remote control the normal
 * LocalPlayer.turn call is intentionally skipped so the pod occupant never turns.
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
        if (!StasisPodClient.isRemoteControl()) {
            original.call(player, deltaYaw, deltaPitch);
            return;
        }

        // Deliberately do not call the vanilla player rotation while piloting.
        StasisPodClient.applyRemoteMouseLook(deltaYaw, deltaPitch);
    }
}
