package dev.silverwall.programmablerobot.mixin.client;

import dev.silverwall.programmablerobot.client.StasisPodClient;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Explicitly submits the pilot's body at the pod while the camera follows a remote robot. */
@Mixin(LevelExtractor.class)
public abstract class StasisPodPlayerRenderMixin {
    @Shadow
    protected abstract EntityRenderState extractEntity(Entity entity, float partialTick);

    @Inject(method = "extractVisibleEntities", at = @At("RETURN"))
    private void programmableRobot$renderPodOccupant(Camera camera, Frustum frustum,
                                                       DeltaTracker deltaTracker,
                                                       LevelRenderState output,
                                                       CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        Player player = client.player;
        if (!StasisPodClient.isRemoteControl() || client.level == null || player == null) return;

        StasisPodClient.pinPodPlayerRotation(client);
        TickRateManager tickRateManager = client.level.tickRateManager();
        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(
                !tickRateManager.isEntityFrozen((Entity) player));
        output.entityRenderStates.add(this.extractEntity(player, partialTick));
    }
}
