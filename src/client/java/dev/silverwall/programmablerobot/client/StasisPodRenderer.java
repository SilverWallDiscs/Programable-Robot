package dev.silverwall.programmablerobot.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silverwall.programmablerobot.block.StasisPodBlock;
import dev.silverwall.programmablerobot.block.entity.StasisPodBlockEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;

public final class StasisPodRenderer implements BlockEntityRenderer<StasisPodBlockEntity, StasisPodRenderState> {
    public StasisPodRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public StasisPodRenderState createRenderState() {
        return new StasisPodRenderState();
    }

    @Override
    public void extractRenderState(StasisPodBlockEntity pod, StasisPodRenderState state,
                                   float partialTick, Vec3 cameraPos,
                                   net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(pod, state, partialTick, cameraPos, overlay);
        state.openProgress = pod.getOpenProgress(partialTick);
        state.facingY = pod.getBlockState().getValue(StasisPodBlock.FACING).toYRot();
    }

    @Override
    public void submit(StasisPodRenderState state, PoseStack poseStack,
                       SubmitNodeCollector queue, CameraRenderState camera) {
        StasisPodModel.submit(state, poseStack, queue);
    }

    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
