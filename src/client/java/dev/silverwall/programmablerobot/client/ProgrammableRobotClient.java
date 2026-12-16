package dev.silverwall.programmablerobot.client;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.client.screen.ComputerScreen;
import dev.silverwall.programmablerobot.network.ComputerOpenPayload;
import dev.silverwall.programmablerobot.registry.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.core.registries.BuiltInClientRegistries;

public final class ProgrammableRobotClient implements ClientModInitializer {
    public static final ModelLayerLocation ROBOT_LAYER =
            new ModelLayerLocation(ProgrammableRobot.id("robot"), "main");

    @Override
    public void onInitializeClient() {
        ModelLayerRegistry.registerModelLayer(ROBOT_LAYER, RobotModel::createBodyLayer);
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.ROBOT, RobotRenderer::new);

        ClientPlayNetworking.registerGlobalReceiver(ComputerOpenPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                if (context.client().screen instanceof ComputerScreen current &&
                        current.currentFile().equals(payload.file())) {
                    current.acceptServerUpdate(payload.file(), payload.content(), payload.status());
                } else {
                    context.client().setScreenAndShow(
                            new ComputerScreen(payload.pos(), payload.file(), payload.content(), payload.status(), payload.entries())
                    );
                }
            });
        });
    }
}
