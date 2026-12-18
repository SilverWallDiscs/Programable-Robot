package dev.silverwall.programmablerobot.block;

import dev.silverwall.programmablerobot.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Block entity anchor for Stasis Pod occupancy and its extended baked model. */
public final class StasisPodBlockEntity extends BlockEntity {
    public StasisPodBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.STASIS_POD, pos, state);
    }
}
