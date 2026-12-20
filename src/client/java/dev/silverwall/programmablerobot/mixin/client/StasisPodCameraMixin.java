package dev.silverwall.programmablerobot.mixin.client;

import dev.silverwall.programmablerobot.client.StasisPodClient;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class StasisPodCameraMixin {
    @Inject(method = "update", at = @At("HEAD"))
    private void programmableRobot$syncRemoteView(DeltaTracker tracker, CallbackInfo ci) {
        StasisPodClient.ensureRobotCamera();
    }

    /**
     * Minecraft 26.4 delegates entity camera alignment from update() to
     * alignWithEntity(float). The setRotation call lives in that method,
     * so modify its arguments there instead of searching update().
     *
     * This keeps the view rotation independent from the network-interpolated
     * entity yaw/pitch while preserving vanilla camera positioning/collision.
     */
    @ModifyArgs(
            method = "alignWithEntity(F)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Camera;setRotation(FF)V"
            )
    )
    private void programmableRobot$overrideRemoteCameraRotation(Args args) {
        if (!StasisPodClient.shouldOverrideRemoteCameraRotation()) return;
        args.set(0, StasisPodClient.getRemoteCameraYaw());
        args.set(1, StasisPodClient.getRemoteCameraPitch());
        StasisPodClient.markRemoteCameraOverrideApplied();
    }
}
