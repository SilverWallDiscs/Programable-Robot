package dev.silverwall.programmablerobot.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Physical footprint of the two-block RobOS computer.
 *
 * The lower half contains the full desk/base footprint. The upper half only
 * occupies the monitor and rear chassis area, leaving the space in front of
 * the screen unobstructed. Shapes rotate with the model's horizontal facing.
 */
public final class ComputerBlockGeometry {
    private static final VoxelShape LOWER = Block.box(0, 0, 0, 16, 16, 16);

    private ComputerBlockGeometry() {}

    public static Direction placementFacing(Direction playerFacing) {
        return playerFacing.getOpposite();
    }

    public static BlockPos basePosition(BlockPos clickedPos, DoubleBlockHalf clickedHalf) {
        return clickedHalf == DoubleBlockHalf.UPPER ? clickedPos.below() : clickedPos;
    }

    public static VoxelShape shape(DoubleBlockHalf half, Direction facing) {
        if (half == DoubleBlockHalf.LOWER) return LOWER;
        return switch (facing) {
            case NORTH -> Block.box(0, 0, 7, 16, 16, 16);
            case EAST -> Block.box(0, 0, 0, 9, 16, 16);
            case SOUTH -> Block.box(0, 0, 0, 16, 16, 9);
            case WEST -> Block.box(7, 0, 0, 16, 16, 16);
            default -> LOWER;
        };
    }
}
