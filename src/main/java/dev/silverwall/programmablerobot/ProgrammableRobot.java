package dev.silverwall.programmablerobot;

import dev.silverwall.programmablerobot.interaction.RobotInteractions;
import dev.silverwall.programmablerobot.automation.RobotFleetCoordinator;
import dev.silverwall.programmablerobot.network.RobotNetworking;
import dev.silverwall.programmablerobot.network.StasisPodNetworking;
import dev.silverwall.programmablerobot.mcp.RobotMcpBridge;
import dev.silverwall.programmablerobot.registry.ModBlockEntities;
import dev.silverwall.programmablerobot.registry.ModBlocks;
import dev.silverwall.programmablerobot.registry.ModEntities;
import dev.silverwall.programmablerobot.registry.ModItemGroups;
import dev.silverwall.programmablerobot.registry.ModItems;
import dev.silverwall.programmablerobot.registry.ModMenus;
import dev.silverwall.programmablerobot.registry.ModSounds;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import dev.silverwall.programmablerobot.python.RobotPythonRuntime;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ProgrammableRobot implements ModInitializer {
    public static final String MOD_ID = "programmable_robot";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        dev.silverwall.programmablerobot.python.RobotExecutionConfig.load();
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof dev.silverwall.programmablerobot.entity.RobotEntity robot) {
                RobotPythonRuntime.stop(robot);
                RobotFleetCoordinator.releaseRobot(robot.getUUID());
            }
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            dev.silverwall.programmablerobot.mcp.RobotMcpCompanionInstaller.installBundled();
            RobotMcpBridge.start(server);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            RobotMcpBridge.stop();
            RobotPythonRuntime.stopAll();
            RobotFleetCoordinator.clear();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            RobotPythonRuntime.stopRunsOwnedBy(handler.player.getUUID());
            RobotFleetCoordinator.releaseOwnedBy(handler.player.getUUID());
            RobotNetworking.clearTaskManagerCache(handler.player.getUUID());
        });
        ModBlocks.register();
        ModSounds.register();
        ModBlockEntities.register();
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((blockEntity, level) -> {
            if (blockEntity instanceof dev.silverwall.programmablerobot.block.ComputerBlockEntity) {
                dev.silverwall.programmablerobot.block.ComputerBlockEntity.registerLoadedComputer(
                        level, blockEntity.getBlockPos());
            }
        });
        ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((blockEntity, level) -> {
            if (blockEntity instanceof dev.silverwall.programmablerobot.block.ComputerBlockEntity) {
                dev.silverwall.programmablerobot.block.ComputerBlockEntity.unregisterLoadedComputer(
                        level, blockEntity.getBlockPos());
            }
        });
        ModItems.register();
        ModItemGroups.register();
        ModEntities.register();
        ModMenus.register();
        RobotNetworking.register();
        RobotInteractions.register();
        StasisPodNetworking.register();

    }
}
