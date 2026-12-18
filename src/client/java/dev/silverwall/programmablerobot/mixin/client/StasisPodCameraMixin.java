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
     * Use a camera-owned rotation, independently from the network-interpolated
     * entity yaw/pitch. This is the same camera pipeline used by mc-starer's
     * camera-only implementation and keeps third-person collision in sync.
     */
    @ModifyArgs(
            method = "update",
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
