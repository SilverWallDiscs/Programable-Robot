package dev.silverwall.programmablerobot.client;

import dev.silverwall.programmablerobot.entity.RobotEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

public final class RobotRenderer extends MobRenderer<RobotEntity, RobotRenderState, RobotModel> {
    private static final Identifier TEXTURE =
            Identifier.withDefaultNamespace("textures/entity/iron_golem/iron_golem.png");

    public RobotRenderer(EntityRendererProvider.Context context) {
        super(context, new RobotModel(context.bakeLayer(ProgrammableRobotClient.ROBOT_LAYER)), 0.35F);
    }

    @Override
    public RobotRenderState createRenderState() {
        return new RobotRenderState();
    }

    @Override
    public void extractRenderState(RobotEntity entity, RobotRenderState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
    }

    @Override
    protected Identifier getTextureLocation(RobotRenderState state) {
        return TEXTURE;
    }
}
