package dev.silverwall.programmablerobot.registry;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.block.ComputerBlockEntity;
import dev.silverwall.programmablerobot.block.StasisPodBlockEntity;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** Block-entity type registration. */
public final class ModBlockEntities {
    public static final BlockEntityType<ComputerBlockEntity> COMPUTER = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            ProgrammableRobot.id("computer"),
            FabricBlockEntityTypeBuilder.create(ComputerBlockEntity::new, ModBlocks.COMPUTER).build()
    );

    public static final BlockEntityType<StasisPodBlockEntity> STASIS_POD = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            ProgrammableRobot.id("stasis_pod"),
            FabricBlockEntityTypeBuilder.create(StasisPodBlockEntity::new, ModBlocks.STASIS_POD).build()
    );

    private ModBlockEntities() {}

    public static void register() {
        // Force static initialization.
    }
}
