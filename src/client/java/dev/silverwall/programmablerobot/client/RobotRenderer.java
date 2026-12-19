package dev.silverwall.programmablerobot.client;

import dev.silverwall.programmablerobot.entity.RobotEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.resources.Identifier;

public final class RobotRenderer extends MobRenderer<RobotEntity, RobotRenderState, RobotModel> {
    public RobotRenderer(EntityRendererProvider.Context context) {
        super(context, new RobotModel(context.bakeLayer(ProgrammableRobotClient.ROBOT_LAYER)), 0.9F);
        this.addLayer(new RobotHeldItemLayer(this));
    }

    @Override
    public RobotRenderState createRenderState() { return new RobotRenderState(); }

    @Override
    public void extractRenderState(RobotEntity entity, RobotRenderState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        state.upgradeMask = entity.getRobotUpgradeMask();
        state.robotColor = entity.getRobotColor();

        // The item layer applies its own tool grip in the right_item bone's local space.
        state.rightHandItemStack = entity.getRobotHand().copy();
        // Vanilla tools carry the TOOL data component. Use Minecraft's normal
        // third-person hand transform for them; ordinary items remain untransformed.
        ItemDisplayContext displayContext =
                state.rightHandItemStack.has(DataComponents.TOOL) ||
                state.rightHandItemStack.is(ItemTags.SWORDS)
                        ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                        : ItemDisplayContext.NONE;
        itemModelResolver.updateForLiving(
                state.rightHandItemState,
                state.rightHandItemStack,
                displayContext,
                entity
        );

        float actionSeconds = entity.getActionAnimationTicks() / 20.0F;
        if (entity.isDancing()) {
            state.animationName = "animation.robot.dance";
            state.animationTime = state.ageInTicks / 20.0F;
        } else if (entity.isSitting()) {
            state.animationName = "animation.robot.sit_idle";
            state.animationTime = state.ageInTicks / 20.0F;
        } else if (entity.isMining()) {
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
    public Identifier getTextureLocation(RobotRenderState state) {
        String color = RobotEntity.normalizeRobotColor(state.robotColor);
        String suffix = "light_blue".equals(color) ? "" : "_" + color;
        return Identifier.fromNamespaceAndPath(
                "programmable_robot",
                "textures/entity/robot/industrial_service_robot" + suffix + ".png"
        );
    }
}
