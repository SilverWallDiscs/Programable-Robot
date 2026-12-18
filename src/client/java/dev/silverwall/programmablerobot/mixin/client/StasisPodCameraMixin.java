package dev.silverwall.programmablerobot.mixin.client;

import dev.silverwall.programmablerobot.client.StasisPodClient;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class StasisPodCameraMixin {
    @Inject(method = "update", at = @At("HEAD"))
    private void programmableRobot$syncRemoteView(DeltaTracker tracker, CallbackInfo ci) {
        StasisPodClient.ensureRobotCamera();
    }
}
