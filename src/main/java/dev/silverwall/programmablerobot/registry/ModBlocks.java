package dev.silverwall.programmablerobot.registry;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.block.ChargingStationBlock;
import dev.silverwall.programmablerobot.block.ComputerBlock;
import dev.silverwall.programmablerobot.block.StasisPodBlock;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class ModBlocks {
    public static final Identifier COMPUTER_ID = ProgrammableRobot.id("computer");
    public static final Block COMPUTER = Registry.register(
            BuiltInRegistries.BLOCK,
            COMPUTER_ID,
            new ComputerBlock(
                    BlockBehaviour.Properties.of()
                            .setId(ResourceKey.create(Registries.BLOCK, COMPUTER_ID))
                            .strength(3.5F)
                            .noOcclusion()
            )
    );

    public static final Identifier CHARGING_STATION_ID = ProgrammableRobot.id("charging_station");
    public static final Block CHARGING_STATION = Registry.register(
            BuiltInRegistries.BLOCK,
            CHARGING_STATION_ID,
            new ChargingStationBlock(BlockBehaviour.Properties.of()
                    .setId(ResourceKey.create(Registries.BLOCK, CHARGING_STATION_ID))
                    .strength(2.0F)
                    .lightLevel(state -> 5))
    );

    public static final Identifier STASIS_POD_ID = ProgrammableRobot.id("stasis_pod");
    public static final Block STASIS_POD = Registry.register(
            BuiltInRegistries.BLOCK,
            STASIS_POD_ID,
            new StasisPodBlock(BlockBehaviour.Properties.of()
                    .setId(ResourceKey.create(Registries.BLOCK, STASIS_POD_ID))
                    .strength(4.0F)
                    .noOcclusion()
                    .noCollission())
    );

    private ModBlocks() {}

    public static void register() {
        // Force static initialization.
    }
}
