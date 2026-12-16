package dev.silverwall.programmablerobot.client;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.core.component.DataComponents;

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

        if (state.rightHandItemStack.has(DataComponents.TOOL)) {
            // Use the model's dedicated tool socket (or right_item as compatibility
            // fallback), then apply the exact vanilla third-person hand transform.
            // ItemModelResolver is already set to THIRD_PERSON_RIGHT_HAND in the renderer.
            getParentModel().translateToRightTool(poseStack);
            poseStack.mulPose(new Matrix4f().rotateX((float) Math.toRadians(-90.0D)));
            poseStack.mulPose(new Matrix4f().rotateY((float) Math.toRadians(180.0D)));
            poseStack.mulPose(new Matrix4f().rotateZ((float) Math.toRadians(60.0D)));
            // The Blockbench socket sits slightly behind the vanilla hand origin;
            // shorten the forward offset so the tool rests closer to the grippers.
            poseStack.translate(1.0F / 16.0F, 0.125F, -0.43F);
        } else {
            // Non-tool objects keep the simpler item grip and right_item socket.
            getParentModel().translateToRightItem(poseStack);
            poseStack.mulPose(new Matrix4f()
                    .rotateZ((float) Math.toRadians(-90.0D))
                    .rotateX((float) Math.toRadians(60.0D)));
            poseStack.scale(0.45F, 0.45F, 0.45F);
            poseStack.translate(0.0F, 0.5F, 0.0F);
        }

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
