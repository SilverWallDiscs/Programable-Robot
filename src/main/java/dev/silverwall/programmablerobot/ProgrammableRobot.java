package dev.silverwall.programmablerobot;

import dev.silverwall.programmablerobot.interaction.RobotInteractions;
import dev.silverwall.programmablerobot.network.RobotNetworking;
import dev.silverwall.programmablerobot.network.StasisPodNetworking;
import dev.silverwall.programmablerobot.registry.ModBlockEntities;
import dev.silverwall.programmablerobot.registry.ModBlocks;
import dev.silverwall.programmablerobot.registry.ModEntities;
import dev.silverwall.programmablerobot.registry.ModItemGroups;
import dev.silverwall.programmablerobot.registry.ModItems;
import dev.silverwall.programmablerobot.registry.ModMenus;
import dev.silverwall.programmablerobot.registry.ModSounds;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTabs;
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

        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS)
                .register(entries -> {
                    entries.accept(ModItems.COMPUTER);
                    entries.accept(ModItems.ROBOT);
                    entries.accept(ModItems.CHARGING_STATION);
                    entries.accept(ModItems.STASIS_POD);
                    entries.accept(ModItems.WINDING_THE_RAM_DISC);
                });
    }
}
