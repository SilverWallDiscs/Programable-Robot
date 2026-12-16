package dev.silverwall.programmablerobot.registry;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.item.RobotItem;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;

public final class ModItems {
    public static final Item COMPUTER = Registry.register(
            BuiltInRegistries.ITEM,
            ProgrammableRobot.id("computer"),
            new BlockItem(
                    ModBlocks.COMPUTER,
                    new Item.Properties().setId(ResourceKey.create(Registries.ITEM, ProgrammableRobot.id("computer")))
            )
    );

    public static final RobotItem ROBOT = Registry.register(
            BuiltInRegistries.ITEM,
            ProgrammableRobot.id("robot"),
            new RobotItem(new Item.Properties()
                    .stacksTo(1)
                    .setId(ResourceKey.create(Registries.ITEM, ProgrammableRobot.id("robot"))))
    );

    private ModItems() {}

    public static void register() {
        // Force static initialization.
    }
}
