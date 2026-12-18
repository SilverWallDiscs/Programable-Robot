package dev.silverwall.programmablerobot.mixin.client;

import dev.silverwall.programmablerobot.client.StasisPodClient;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Keeps the real player model visible at the pod while the camera is inside a remote robot. */
@Mixin(LevelRenderer.class)
public abstract class StasisPodPlayerRenderMixin {
    @Redirect(
            method = "extractVisibleEntities",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Camera;entity()Lnet/minecraft/world/entity/Entity;",
                    ordinal = 3
            )
    )
    private Entity programmableRobot$keepPodOccupantVisible(Camera camera) {
        Minecraft client = Minecraft.getInstance();
        if (StasisPodClient.isRemoteControl() && client.player != null) {
            return client.player;
        }
        return camera.entity();
    }
}
