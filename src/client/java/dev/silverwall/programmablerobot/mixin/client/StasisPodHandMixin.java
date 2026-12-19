package dev.silverwall.programmablerobot.mixin.client;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.silverwall.programmablerobot.client.StasisPodClient;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class StasisPodHandMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void programmableRobot$hidePilotHand(CameraRenderState cameraState,
                                                  PlayerRenderState playerRenderState,
                                                  GpuTextureView texture,
                                                  CallbackInfo ci) {
        if (StasisPodClient.isRemoteControl()) ci.cancel();
    }
}
