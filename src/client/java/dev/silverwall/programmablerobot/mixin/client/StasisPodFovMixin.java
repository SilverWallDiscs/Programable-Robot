package dev.silverwall.programmablerobot.mixin.client;

import dev.silverwall.programmablerobot.client.StasisPodClient;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Expands the lens to an almost unreadable FOV before smoothly restoring it. */
@Mixin(GameRenderer.class)
public abstract class StasisPodFovMixin {
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void programmableRobot$stretchTransitionFov(Camera camera, float partialTick,
                                                          boolean changingFov,
                                                          CallbackInfoReturnable<Float> cir) {
        if (!StasisPodClient.isTransitionActive()) return;
        float stretched = cir.getReturnValue() + StasisPodClient.getTransitionFovBoost(partialTick);
        cir.setReturnValue(Math.min(178.0F, stretched));
    }
}
