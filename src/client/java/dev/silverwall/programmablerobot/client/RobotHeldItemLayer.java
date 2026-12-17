package dev.silverwall.programmablerobot.client;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;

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

        if (state.rightHandItemStack.is(ItemTags.SWORDS)) {
            // The item display context supplies the sword model's third-person
            // transform, but it does not replace the hand pose used by vanilla
            // ItemInHandLayer. Match that layer after anchoring at our gripper:
            // rotate the item into the hand and place it forward from the socket.
            getParentModel().translateToRightTool(poseStack);
            poseStack.mulPose(new Matrix4f().rotateX((float) Math.toRadians(-90.0D)));
            poseStack.mulPose(new Matrix4f().rotateY((float) Math.toRadians(180.0D)));
            poseStack.translate(1.0F / 16.0F, 0.125F, -0.625F);
        } else if (state.rightHandItemStack.has(DataComponents.TOOL)) {
            // Tools use the dedicated tool socket when the model provides one,
            // otherwise they fall back to the right_item attachment.
            getParentModel().translateToRightTool(poseStack);
            poseStack.mulPose(new Matrix4f().rotateX((float) Math.toRadians(-90.0D)));
            poseStack.mulPose(new Matrix4f().rotateY((float) Math.toRadians(180.0D)));
            poseStack.mulPose(new Matrix4f().rotateX((float) Math.toRadians(60.0D)));
            poseStack.translate(1.0F / 16.0F, 0.125F, -0.34F);
        } else {
            // Non-tool objects keep the simpler item grip and right_item socket.
            getParentModel().translateToRightItem(poseStack);
            poseStack.mulPose(new Matrix4f()
                    .rotateZ((float) Math.toRadians(-90.0D))
                    .rotateX((float) Math.toRadians(60.0D)));
            poseStack.scale(0.45F, 0.45F, 0.45F);
            poseStack.translate(0.0F, 0.5F, 0.0F);
        }

        // Do not inherit the robot's team/glow outline color: it makes the
        // held item render with an unwanted colored silhouette (red in the screenshot).
        // Zero keeps the item's original texture and foil/glint rendering.
        state.rightHandItemState.submit(
                poseStack,
                submitNodeCollector,
                lightCoords,
                0,
                0
        );
        poseStack.popPose();
    }
}
