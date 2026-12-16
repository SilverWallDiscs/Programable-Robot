package dev.silverwall.programmablerobot.client;

import dev.silverwall.programmablerobot.entity.RobotEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.resources.Identifier;

public final class RobotRenderer extends MobRenderer<RobotEntity, RobotRenderState, RobotModel> {
    private static final Identifier TEXTURE =
            Identifier.fromNamespaceAndPath("programmable_robot", "textures/entity/robot.png");

    public RobotRenderer(EntityRendererProvider.Context context) {
        super(context, new RobotModel(context.bakeLayer(ProgrammableRobotClient.ROBOT_LAYER)), 0.9F);
        this.addLayer(new RobotHeldItemLayer(this));
    }

    @Override
    public RobotRenderState createRenderState() { return new RobotRenderState(); }

    @Override
    public void extractRenderState(RobotEntity entity, RobotRenderState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);

        // The robot's Python equip() API stores its active tool in MAIN_HAND,
        // but the custom Blockbench rig intentionally grips it in left_item.
        state.leftHandItemStack = entity.getRobotHand().copy();
        itemModelResolver.updateForLiving(
                state.leftHandItemState,
                state.leftHandItemStack,
                ItemDisplayContext.THIRD_PERSON_LEFT_HAND,
                entity
        );

        float actionSeconds = entity.getActionAnimationTicks() / 20.0F;
        if (entity.isMining()) {
            state.animationName = "animation.robot.mine";
            state.animationTime = actionSeconds;
        } else if (entity.isJumping()) {
            state.animationName = "animation.robot.jump";
            state.animationTime = actionSeconds;
        } else if (entity.isWalking()) {
            state.animationName = "animation.robot.walk";
            // This clock is continuous across adjacent move() calls and only
            // resets after the entity has genuinely returned to idle.
            state.animationTime = entity.getWalkAnimationTicks() * 0.114F;
        } else {
            state.animationName = "animation.robot.idle";
            state.animationTime = state.ageInTicks / 20.0F;
        }
    }

    @Override
    public Identifier getTextureLocation(RobotRenderState state) { return TEXTURE; }
}
