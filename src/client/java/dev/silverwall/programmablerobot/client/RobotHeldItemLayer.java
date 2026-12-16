package dev.silverwall.programmablerobot.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

/**
 * Draws the robot's equipped stack at the animated Blockbench right_item bone.
 * The model owns the grip point so the item follows every parent arm animation.
 */
public final class RobotHeldItemLayer extends RenderLayer<RobotRenderState, RobotModel> {
    public RobotHeldItemLayer(RenderLayerParent<RobotRenderState, RobotModel> renderer) {
        super(renderer);
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector submitNodeCollector,
                       int lightCoords, RobotRenderState state, float yRot, float xRot) {
        if (state.rightHandItemStack.isEmpty() || state.rightHandItemState.isEmpty()) return;

        poseStack.pushPose();
        getParentModel().translateToRightItem(poseStack);

        // Tool grip: turn the item onto the robot's palm, then angle it forward.
        poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(60.0F));

        state.rightHandItemState.submit(
                poseStack,
                submitNodeCollector,
                lightCoords,
                0,
                state.outlineColor
        );
        poseStack.popPose();
    }
}
