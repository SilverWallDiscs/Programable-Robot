package dev.silverwall.programmablerobot.registry;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.block.ComputerBlockEntity;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ModBlockEntities {
    public static final BlockEntityType<ComputerBlockEntity> COMPUTER = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            ProgrammableRobot.id("computer"),
            FabricBlockEntityTypeBuilder.create(ComputerBlockEntity::new, ModBlocks.COMPUTER).build()
    );

    private ModBlockEntities() {}

    public static void register() {
        // Force static initialization.
    }
}
