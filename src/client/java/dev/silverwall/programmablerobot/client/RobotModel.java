package dev.silverwall.programmablerobot.client;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;

public final class RobotModel extends EntityModel<RobotRenderState> {
    private final ModelPart body;
    private final ModelPart leftArm;
    private final ModelPart rightArm;
    private final ModelPart leftLeg;
    private final ModelPart rightLeg;

    public RobotModel(ModelPart root) {
        super(root);
        body = root.getChild("body");
        leftArm = root.getChild("left_arm");
        rightArm = root.getChild("right_arm");
        leftLeg = root.getChild("left_leg");
        rightLeg = root.getChild("right_leg");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        root.addOrReplaceChild("body",
                CubeListBuilder.create().texOffs(0, 0)
                        .addBox(-4.0F, -7.0F, -2.5F, 8.0F, 8.0F, 5.0F),
                PartPose.offset(0.0F, 15.0F, 0.0F));

        root.addOrReplaceChild("head",
                CubeListBuilder.create().texOffs(0, 14)
                        .addBox(-3.5F, -6.0F, -3.0F, 7.0F, 6.0F, 6.0F),
                PartPose.offset(0.0F, 8.0F, 0.0F));

        root.addOrReplaceChild("left_arm",
                CubeListBuilder.create().texOffs(24, 0)
                        .addBox(-1.0F, 0.0F, -1.0F, 2.0F, 8.0F, 2.0F),
                PartPose.offset(5.0F, 9.0F, 0.0F));

        root.addOrReplaceChild("right_arm",
                CubeListBuilder.create().texOffs(24, 0)
                        .addBox(-1.0F, 0.0F, -1.0F, 2.0F, 8.0F, 2.0F),
                PartPose.offset(-5.0F, 9.0F, 0.0F));

        root.addOrReplaceChild("left_leg",
                CubeListBuilder.create().texOffs(32, 0)
                        .addBox(-1.5F, 0.0F, -1.5F, 3.0F, 6.0F, 3.0F),
                PartPose.offset(2.0F, 17.0F, 0.0F));

        root.addOrReplaceChild("right_leg",
                CubeListBuilder.create().texOffs(32, 0)
                        .addBox(-1.5F, 0.0F, -1.5F, 3.0F, 6.0F, 3.0F),
                PartPose.offset(-2.0F, 17.0F, 0.0F));

        return LayerDefinition.create(mesh, 64, 64);
    }

    @Override
    public void setupAnim(RobotRenderState state) {
        float swing = state.walkAnimationPos * 0.6662F;
        float amount = Math.min(1.0F, state.walkAnimationSpeed);
        float legSwing = Mth.cos(swing) * 1.15F * amount;

        leftLeg.xRot = legSwing;
        rightLeg.xRot = Mth.cos(swing + Mth.PI) * 1.15F * amount;
        leftArm.xRot = -Mth.cos(swing) * 0.65F * amount;
        rightArm.xRot = Mth.cos(swing) * 0.65F * amount;

        body.y = 15.0F + Mth.abs(Mth.sin(swing * 2.0F)) * 0.12F * amount;
        body.zRot = Mth.sin(swing) * 0.035F * amount;

        if (state.mining) {
            rightArm.xRot = -1.05F + Mth.sin(state.ageInTicks * 0.95F) * 0.38F;
            leftArm.xRot = -0.25F;
            body.zRot = 0.0F;
        }
    }
}
