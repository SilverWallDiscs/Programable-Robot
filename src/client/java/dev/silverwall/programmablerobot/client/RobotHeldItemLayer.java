package dev.silverwall.programmablerobot.client;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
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

        // The Blockbench right_item pivot sits between the two gripper fingers.
        // Minecraft's item is rendered in ItemDisplayContext.NONE, so orient it
        // entirely in this local hand space instead of mixing in player-hand transforms.
        // A +Y item axis becomes the robot's outward +X tool axis after the -90° Z turn.
        poseStack.mulPose(new Matrix4f()
                .rotateZ((float) Math.toRadians(-90.0D))
                .rotateX((float) Math.toRadians(60.0D)));
        poseStack.scale(0.45F, 0.45F, 0.45F);
        // Move the bottom/grip end of a centered generated item into the gripper.
        poseStack.translate(0.0F, 0.5F, 0.0F);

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
