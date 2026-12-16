package dev.silverwall.programmablerobot.client;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/**
 * Runtime model converted from the industrial_service_robot.bbmodel supplied
 * with the project. Blockbench Y-up coordinates are converted to Minecraft Y-down
 * coordinates while retaining all named pivots and nested groups.
 */
public final class RobotModel extends EntityModel<RobotRenderState> {
    private static final float BODY_Y = 11.0F;
    private static final float HEAD_Y = 2.0F;
    private final ModelPart body;
    private final ModelPart head;
    private final ModelPart leftArm;
    private final ModelPart rightArm;
    private final ModelPart leftLeg;
    private final ModelPart rightLeg;
    private final ModelPart leftElbow;
    private final ModelPart rightElbow;
    private final ModelPart leftKnee;
    private final ModelPart rightKnee;
    private final ModelPart leftFoot;
    private final ModelPart rightFoot;
    private final ModelPart leftAntenna;
    private final ModelPart rightAntenna;

    public RobotModel(ModelPart root) {
        super(root);
        body = root.getChild("body");
        head = root.getChild("head");
        leftArm = root.getChild("left_arm");
        rightArm = root.getChild("right_arm");
        leftLeg = root.getChild("left_leg");
        rightLeg = root.getChild("right_leg");
        leftElbow = leftArm.getChild("left_elbow");
        rightElbow = rightArm.getChild("right_elbow");
        leftKnee = leftLeg.getChild("left_knee");
        rightKnee = rightLeg.getChild("right_knee");
        leftFoot = leftKnee.getChild("left_foot");
        rightFoot = rightKnee.getChild("right_foot");
        leftAntenna = head.getChild("left_antenna");
        rightAntenna = head.getChild("right_antenna");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        PartDefinition body = root.addOrReplaceChild("body",
                CubeListBuilder.create()
                .texOffs(16, 27)
                .addBox(-4.0F, -2.0F, -2.0F, 8.0F, 2.0F, 4.0F)
                .texOffs(16, 33)
                .addBox(-3.0F, -3.0F, -2.0F, 6.0F, 1.0F, 4.0F)
                .texOffs(0, 0)
                .addBox(-5.0F, -9.0F, -3.0F, 10.0F, 6.0F, 6.0F)
                .texOffs(0, 42)
                .addBox(-4.0F, -9.0F, -4.0F, 8.0F, 2.0F, 1.0F)
                .texOffs(16, 38)
                .addBox(-3.0F, -7.0F, -4.0F, 6.0F, 3.0F, 1.0F)
                .texOffs(0, 39)
                .addBox(-2.0F, -2.0F, -3.0F, 4.0F, 2.0F, 1.0F)
                .texOffs(40, 27)
                .addBox(-3.0F, -8.0F, 3.0F, 6.0F, 4.0F, 2.0F)
                .texOffs(36, 33)
                .addBox(-2.0F, -10.0F, -2.0F, 4.0F, 1.0F, 4.0F),
                PartPose.offset(0.0F, 11.0F, 0.0F));
        PartDefinition head = root.addOrReplaceChild("head",
                CubeListBuilder.create()
                .texOffs(32, 0)
                .addBox(-4.0F, -6.0F, -3.0F, 8.0F, 5.0F, 6.0F)
                .texOffs(30, 38)
                .addBox(-3.0F, -5.0F, -4.0F, 6.0F, 3.0F, 1.0F)
                .texOffs(0, 34)
                .addBox(-2.0F, -7.0F, -2.0F, 4.0F, 1.0F, 4.0F)
                .texOffs(58, 19)
                .addBox(4.0F, -5.0F, -1.0F, 1.0F, 3.0F, 2.0F)
                .texOffs(58, 19)
                .addBox(-5.0F, -5.0F, -1.0F, 1.0F, 3.0F, 2.0F),
                PartPose.offset(0.0F, 2.0F, 0.0F));
        head.addOrReplaceChild("left_antenna",
                CubeListBuilder.create()
                .texOffs(60, 0)
                .addBox(-0.5F, -2.0F, -0.5F, 1.0F, 2.0F, 1.0F),
                PartPose.offset(-4.5F, -5.0F, 0.5F));
        head.addOrReplaceChild("right_antenna",
                CubeListBuilder.create()
                .texOffs(60, 0)
                .addBox(-0.5F, -2.0F, -0.5F, 1.0F, 2.0F, 1.0F),
                PartPose.offset(4.5F, -5.0F, 0.5F));

        PartDefinition leftArm = root.addOrReplaceChild("left_arm",
                CubeListBuilder.create()
                .texOffs(52, 11)
                .addBox(-1.0F, -2.0F, -2.0F, 2.0F, 4.0F, 4.0F)
                .texOffs(0, 20)
                .addBox(-3.0F, -3.0F, -3.0F, 4.0F, 1.0F, 6.0F)
                .texOffs(32, 19)
                .addBox(-4.0F, -2.0F, -2.0F, 3.0F, 4.0F, 4.0F),
                PartPose.offset(-6.0F, 5.0F, 0.0F));
        PartDefinition leftElbow = leftArm.addOrReplaceChild("left_elbow",
                CubeListBuilder.create()
                .texOffs(20, 20)
                .addBox(-1.0F, -1.0F, -2.0F, 2.0F, 2.0F, 4.0F)
                .texOffs(0, 12)
                .addBox(-5.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(-5.0F, 0.0F, 0.0F));
        PartDefinition leftWrist = leftElbow.addOrReplaceChild("left_wrist",
                CubeListBuilder.create()
                .texOffs(44, 38)
                .addBox(-1.0F, -1.0F, -1.0F, 1.0F, 2.0F, 2.0F),
                PartPose.offset(-5.0F, 0.0F, 0.0F));
        PartDefinition leftHand = leftWrist.addOrReplaceChild("left_hand",
                CubeListBuilder.create()
                .texOffs(46, 19)
                .addBox(-2.0F, -2.0F, -2.0F, 2.0F, 4.0F, 4.0F)
                .texOffs(52, 33)
                .addBox(-4.0F, -2.0F, -2.0F, 2.0F, 1.0F, 4.0F)
                .texOffs(52, 33)
                .addBox(-4.0F, 1.0F, -2.0F, 2.0F, 1.0F, 4.0F)
                .texOffs(50, 38)
                .addBox(-3.0F, -1.0F, -1.0F, 1.0F, 2.0F, 2.0F),
                PartPose.offset(-1.0F, 0.0F, 0.0F));
        leftHand.addOrReplaceChild("left_item",
                CubeListBuilder.create(),
                PartPose.offset(-3.0F, 0.0F, 0.0F));

        PartDefinition rightArm = root.addOrReplaceChild("right_arm",
                CubeListBuilder.create()
                .texOffs(52, 11)
                .addBox(-1.0F, -2.0F, -2.0F, 2.0F, 4.0F, 4.0F)
                .texOffs(0, 20)
                .addBox(-1.0F, -3.0F, -3.0F, 4.0F, 1.0F, 6.0F)
                .texOffs(32, 19)
                .addBox(1.0F, -2.0F, -2.0F, 3.0F, 4.0F, 4.0F),
                PartPose.offset(6.0F, 5.0F, 0.0F));
        PartDefinition rightElbow = rightArm.addOrReplaceChild("right_elbow",
                CubeListBuilder.create()
                .texOffs(20, 20)
                .addBox(-1.0F, -1.0F, -2.0F, 2.0F, 2.0F, 4.0F)
                .texOffs(0, 12)
                .addBox(1.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(5.0F, 0.0F, 0.0F));
        PartDefinition rightWrist = rightElbow.addOrReplaceChild("right_wrist",
                CubeListBuilder.create()
                .texOffs(44, 38)
                .addBox(0.0F, -1.0F, -1.0F, 1.0F, 2.0F, 2.0F),
                PartPose.offset(5.0F, 0.0F, 0.0F));
        PartDefinition rightHand = rightWrist.addOrReplaceChild("right_hand",
                CubeListBuilder.create()
                .texOffs(46, 19)
                .addBox(0.0F, -2.0F, -2.0F, 2.0F, 4.0F, 4.0F)
                .texOffs(52, 33)
                .addBox(2.0F, -2.0F, -2.0F, 2.0F, 1.0F, 4.0F)
                .texOffs(52, 33)
                .addBox(2.0F, 1.0F, -2.0F, 2.0F, 1.0F, 4.0F)
                .texOffs(50, 38)
                .addBox(2.0F, -1.0F, -1.0F, 1.0F, 2.0F, 2.0F),
                PartPose.offset(1.0F, 0.0F, 0.0F));
        rightHand.addOrReplaceChild("right_item",
                CubeListBuilder.create(),
                PartPose.offset(3.0F, 0.0F, 0.0F));

        PartDefinition leftLeg = root.addOrReplaceChild("left_leg",
                CubeListBuilder.create()
                .texOffs(56, 38)
                .addBox(-1.0F, 0.0F, -1.0F, 2.0F, 1.0F, 2.0F)
                .texOffs(0, 27)
                .addBox(-2.0F, 1.0F, -2.0F, 4.0F, 3.0F, 4.0F),
                PartPose.offset(-3.0F, 11.0F, 0.0F));
        PartDefinition leftKnee = leftLeg.addOrReplaceChild("left_knee",
                CubeListBuilder.create()
                .texOffs(56, 27)
                .addBox(-1.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F)
                .texOffs(58, 24)
                .addBox(-1.0F, -1.0F, -2.0F, 2.0F, 2.0F, 1.0F)
                .texOffs(16, 12)
                .addBox(-2.0F, 1.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(0.0F, 5.0F, 0.0F));
        leftKnee.addOrReplaceChild("left_foot",
                CubeListBuilder.create()
                .texOffs(56, 41)
                .addBox(-1.0F, -0.5F, -1.0F, 2.0F, 1.0F, 2.0F)
                .texOffs(32, 11)
                .addBox(-2.0F, 0.5F, -4.0F, 4.0F, 2.0F, 6.0F)
                .texOffs(18, 42)
                .addBox(-2.0F, 1.5F, -5.0F, 4.0F, 1.0F, 1.0F),
                PartPose.offset(0.0F, 5.5F, 0.0F));

        PartDefinition rightLeg = root.addOrReplaceChild("right_leg",
                CubeListBuilder.create()
                .texOffs(56, 38)
                .addBox(-1.0F, 0.0F, -1.0F, 2.0F, 1.0F, 2.0F)
                .texOffs(0, 27)
                .addBox(-2.0F, 1.0F, -2.0F, 4.0F, 3.0F, 4.0F),
                PartPose.offset(3.0F, 11.0F, 0.0F));
        PartDefinition rightKnee = rightLeg.addOrReplaceChild("right_knee",
                CubeListBuilder.create()
                .texOffs(56, 27)
                .addBox(-1.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F)
                .texOffs(58, 24)
                .addBox(-1.0F, -1.0F, -2.0F, 2.0F, 2.0F, 1.0F)
                .texOffs(16, 12)
                .addBox(-2.0F, 1.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(0.0F, 5.0F, 0.0F));
        rightKnee.addOrReplaceChild("right_foot",
                CubeListBuilder.create()
                .texOffs(56, 41)
                .addBox(-1.0F, -0.5F, -1.0F, 2.0F, 1.0F, 2.0F)
                .texOffs(32, 11)
                .addBox(-2.0F, 0.5F, -4.0F, 4.0F, 2.0F, 6.0F)
                .texOffs(18, 42)
                .addBox(-2.0F, 1.5F, -5.0F, 4.0F, 1.0F, 1.0F),
                PartPose.offset(0.0F, 5.5F, 0.0F));

        return LayerDefinition.create(mesh, 64, 64);
    }

    @Override
    public void setupAnim(RobotRenderState state) {
        float age = state.ageInTicks;
        float swing = state.walkAnimationPos * 0.6662F;
        float amount = Math.max(0.0F, Math.min(1.0F, state.walkAnimationSpeed));
        float legSwing = Mth.cos(swing) * 0.72F * amount;

        body.y = BODY_Y + Mth.abs(Mth.sin(age * 0.08F)) * 0.045F +
                Mth.abs(Mth.sin(swing * 2.0F)) * 0.10F * amount;
        body.zRot = Mth.sin(swing) * 0.025F * amount;
        head.y = HEAD_Y + Mth.sin(age * 0.08F) * 0.025F;
        head.yRot = Mth.sin(age * 0.025F) * 0.045F;
        leftAntenna.zRot = Mth.sin(age * 0.11F) * 0.035F;
        rightAntenna.zRot = -Mth.sin(age * 0.11F) * 0.035F;

        leftLeg.xRot = legSwing;
        rightLeg.xRot = -legSwing;
        leftKnee.xRot = Math.max(0.0F, -Mth.sin(swing)) * 0.22F * amount;
        rightKnee.xRot = Math.max(0.0F, Mth.sin(swing)) * 0.22F * amount;
        leftFoot.xRot = -leftKnee.xRot * 0.45F;
        rightFoot.xRot = -rightKnee.xRot * 0.45F;
        leftArm.xRot = -Mth.cos(swing) * 0.48F * amount;
        rightArm.xRot = Mth.cos(swing) * 0.48F * amount;
        leftElbow.xRot = Math.max(0.0F, Mth.sin(swing)) * 0.12F * amount;
        rightElbow.xRot = Math.max(0.0F, -Mth.sin(swing)) * 0.12F * amount;

        if (state.airborne) {
            leftArm.xRot = -0.48F;
            rightArm.xRot = -0.48F;
            leftElbow.xRot = -0.16F;
            rightElbow.xRot = -0.16F;
            leftLeg.xRot = 0.26F;
            rightLeg.xRot = 0.26F;
        }

        if (state.mining) {
            rightArm.xRot = -1.30F + Mth.sin(age * 0.95F) * 0.32F;
            rightElbow.xRot = -0.28F + Mth.sin(age * 0.95F) * 0.12F;
            leftArm.xRot = -0.18F;
            leftElbow.xRot = 0.05F;
            body.zRot = 0.0F;
        }
    }
}
