package dev.silverwall.programmablerobot.registry;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

/** Dedicated creative inventory tab for the robot's fifteen upgrade modules. */
public final class ModItemGroups {
    public static final CreativeModeTab ROBOT_UPGRADES = Registry.register(
            BuiltInRegistries.CREATIVE_MODE_TAB,
            ProgrammableRobot.id("robot_upgrades"),
            FabricCreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.programmable_robot.robot_upgrades"))
                    .icon(() -> new ItemStack(ModItems.UPGRADE_ANTENNA))
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.UPGRADE_ANTENNA);
                        output.accept(ModItems.UPGRADE_JETPACK);
                        output.accept(ModItems.UPGRADE_EXTENDED_BATTERY);
                        output.accept(ModItems.UPGRADE_SOLAR_PANEL);
                        output.accept(ModItems.UPGRADE_TURBO_SERVOS);
                        output.accept(ModItems.UPGRADE_SCANNER);
                        output.accept(ModItems.UPGRADE_NETWORK_MODULE);
                        output.accept(ModItems.UPGRADE_ARMOR_PLATING);
                        output.accept(ModItems.UPGRADE_MAGNET);
                        output.accept(ModItems.UPGRADE_SECURITY_LOCK);
                        output.accept(ModItems.UPGRADE_THERMAL_VISOR);
                        output.accept(ModItems.UPGRADE_FARMING_MODULE);
                        output.accept(ModItems.UPGRADE_CHUNK_ANCHOR);
                        output.accept(ModItems.UPGRADE_LONG_ARM);
                        output.accept(ModItems.UPGRADE_HOME_BEACON);
                    })
                    .build()
    );

    private ModItemGroups() {}

    public static void register() {
        // Force static initialization after ModItems has registered every module.
    }
}
