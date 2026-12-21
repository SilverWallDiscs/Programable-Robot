package dev.silverwall.programmablerobot.client;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.client.robos.RobOSScreen;
import dev.silverwall.programmablerobot.client.screen.ComputerScreen;
import dev.silverwall.programmablerobot.client.screen.RobotScreen;
import dev.silverwall.programmablerobot.client.screen.StasisContainerScreen;
import dev.silverwall.programmablerobot.client.render.StasisPodRenderer;
import dev.silverwall.programmablerobot.client.render.StasisPodRenderState;
import dev.silverwall.programmablerobot.network.ComputerOpenPayload;
import dev.silverwall.programmablerobot.network.ComputerOpenPayloadRoute;
import dev.silverwall.programmablerobot.network.ComputerLogUpdatePayload;
import dev.silverwall.programmablerobot.network.ComputerExplorerPayload;
import dev.silverwall.programmablerobot.network.ComputerDiagnosticPayload;
import dev.silverwall.programmablerobot.network.ComputerFlowTracePayload;
import dev.silverwall.programmablerobot.network.ComputerTaskManagerPayload;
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
    private static RobOSScreen activeRobOSScreen;

    public static void clearActiveScreen(ComputerScreen screen) {
        if (activeComputerScreen == screen) activeComputerScreen = null;
    }

    public static void clearRobOSScreen(RobOSScreen screen) {
        if (activeRobOSScreen == screen) activeRobOSScreen = null;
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
                if (activeRobOSScreen != null && activeRobOSScreen.belongsTo(payload.pos())) {
                    activeRobOSScreen.acceptExplorerUpdate(payload.entries());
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
                if (activeRobOSScreen != null && activeRobOSScreen.belongsTo(payload.pos())) {
                    activeRobOSScreen.acceptDiagnostic(
                            payload.file(), payload.line(), payload.message(), payload.revision()
                    );
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(ComputerFlowTracePayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                if (activeRobOSScreen != null && activeRobOSScreen.belongsTo(payload.pos())) {
                    activeRobOSScreen.acceptFlowTrace(
                            payload.file(), payload.activeNodeId(), payload.previousNodeId(),
                            payload.state(), payload.line(), payload.message(), payload.suggestion(),
                            payload.breakpoints(), payload.watches(), payload.history()
                    );
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(ComputerTaskManagerPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                if (activeRobOSScreen != null && activeRobOSScreen.belongsTo(payload.pos())) {
                    activeRobOSScreen.acceptTaskManagerSnapshot(payload.snapshot());
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(ComputerLogUpdatePayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                if (activeComputerScreen != null &&
                        activeComputerScreen.matches(payload.pos(), payload.file())) {
                    activeComputerScreen.acceptServerUpdate(
                            payload.file(), payload.content(), payload.status(), payload.entries()
                    );
                }
                if (activeRobOSScreen != null && activeRobOSScreen.belongsTo(payload.pos())) {
                    activeRobOSScreen.acceptLogUpdate(payload.file(), payload.content(),
                            payload.status(), payload.entries());
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(ComputerOpenPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                ComputerOpenPayloadRoute.Destination destination = ComputerOpenPayloadRoute.resolve(
                        activeRobOSScreen != null && activeRobOSScreen.belongsTo(payload.pos()),
                        activeComputerScreen != null && activeComputerScreen.belongsTo(payload.pos()),
                        activeComputerScreen != null && activeComputerScreen.matches(payload.pos(), payload.file())
                );

                switch (destination) {
                    case UPDATE_ROBOS -> {
                        if (activeRobOSScreen != null) {
                            activeRobOSScreen.acceptServerUpdate(
                                    payload.file(), payload.content(), payload.status(), payload.entries()
                            );
                        }
                    }
                    case UPDATE_COMPUTER -> {
                        if (activeComputerScreen != null) {
                            activeComputerScreen.acceptServerUpdate(
                                    payload.file(), payload.content(), payload.status(), payload.entries()
                            );
                        }
                    }
                    case OPEN_ROBOS -> {
                        RobOSScreen next = new RobOSScreen(
                                payload.pos(), payload.status(), payload.entries()
                        );
                        activeRobOSScreen = next;
                        context.client().setScreenAndShow(next);
                    }
                    case IGNORE -> {
                        // A payload for a different file on the active computer must not replace it.
                    }
                }
            });
        });
    }
}
