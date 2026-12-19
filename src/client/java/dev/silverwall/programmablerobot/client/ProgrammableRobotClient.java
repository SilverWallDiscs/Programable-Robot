package dev.silverwall.programmablerobot.client;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.client.screen.ComputerScreen;
import dev.silverwall.programmablerobot.client.screen.RobotScreen;
import dev.silverwall.programmablerobot.client.screen.StasisContainerScreen;
import dev.silverwall.programmablerobot.client.render.StasisPodRenderer;
import dev.silverwall.programmablerobot.client.render.StasisPodRenderState;
import dev.silverwall.programmablerobot.network.ComputerOpenPayload;
import dev.silverwall.programmablerobot.network.ComputerLogUpdatePayload;
import dev.silverwall.programmablerobot.network.ComputerExplorerPayload;
import dev.silverwall.programmablerobot.network.ComputerDiagnosticPayload;
import dev.silverwall.programmablerobot.registry.ModEntities;
import dev.silverwall.programmablerobot.registry.ModMenus;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.core.WritableRegistry;
import net.minecraft.core.Registry;

public final class ProgrammableRobotClient implements ClientModInitializer {
    private static ComputerScreen activeComputerScreen;

    public static void clearActiveScreen(ComputerScreen screen) {
        if (activeComputerScreen == screen) activeComputerScreen = null;
    }
    public static final ModelLayerLocation ROBOT_LAYER =
            new ModelLayerLocation(ProgrammableRobot.id("robot"), "main");

    @Override
    public void onInitializeClient() {
        StasisPodClient.initialize();
        StasisPodHud.register();
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,
                ProgrammableRobot.id("stasis_pod"),
                (net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider<dev.silverwall.programmablerobot.block.StasisPodBlockEntity, StasisPodRenderState>) StasisPodRenderer::new);
        ModelLayerRegistry.registerModelLayer(ROBOT_LAYER, RobotModel::createBodyLayer);
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.ROBOT, RobotRenderer::new);
        MenuScreens.register(
                (WritableRegistry<MenuScreens.ScreenConstructor<?, ?>>) BuiltInClientRegistries.MENU_SCREEN,
                ModMenus.ROBOT_MENU,
                RobotScreen::new
        );

        MenuScreens.register(
                (WritableRegistry<MenuScreens.ScreenConstructor<?, ?>>) BuiltInClientRegistries.MENU_SCREEN,
                ModMenus.STASIS_CONTAINER_MENU,
                StasisContainerScreen::new
        );

        ClientPlayNetworking.registerGlobalReceiver(ComputerExplorerPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                if (activeComputerScreen != null && activeComputerScreen.belongsTo(payload.pos())) {
                    activeComputerScreen.acceptExplorerUpdate(payload.entries());
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(ComputerDiagnosticPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                if (activeComputerScreen != null && activeComputerScreen.belongsTo(payload.pos())) {
                    activeComputerScreen.acceptDiagnostic(
                            payload.file(), payload.line(), payload.message(), payload.revision()
                    );
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(ComputerLogUpdatePayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                // Log output may refresh the console only when the player opened that file manually.
                if (activeComputerScreen != null &&
                        activeComputerScreen.matches(payload.pos(), payload.file())) {
                    activeComputerScreen.acceptServerUpdate(
                            payload.file(), payload.content(), payload.status(), payload.entries()
                    );
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(ComputerOpenPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                if (activeComputerScreen != null && activeComputerScreen.belongsTo(payload.pos())) {
                    // Ignore late replies for the previously opened file on this same computer.
                    if (activeComputerScreen.matches(payload.pos(), payload.file())) {
                        activeComputerScreen.acceptServerUpdate(
                                payload.file(), payload.content(), payload.status(), payload.entries()
                        );
                    }
                } else {
                    ComputerScreen next = new ComputerScreen(
                            payload.pos(), payload.file(), payload.content(), payload.status(), payload.entries()
                    );
                    activeComputerScreen = next;
                    context.client().setScreenAndShow(next);
                }
            });
        });
    }
}
