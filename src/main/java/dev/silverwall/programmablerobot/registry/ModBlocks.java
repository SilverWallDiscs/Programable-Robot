package dev.silverwall.programmablerobot.registry;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.block.ComputerBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.core.Registry;

public final class ModBlocks {
    public static final Identifier COMPUTER_ID = ProgrammableRobot.id("computer");

    public static final Block COMPUTER = Registry.register(
            BuiltInRegistries.BLOCK,
            COMPUTER_ID,
            new ComputerBlock(
                    BlockBehaviour.Properties.of()
                            .setId(ResourceKey.create(Registries.BLOCK, COMPUTER_ID))
                            .strength(3.5F)
            )
    );

    private ModBlocks() {}

    public static void register() {
        // Force static initialization.
    }
}
