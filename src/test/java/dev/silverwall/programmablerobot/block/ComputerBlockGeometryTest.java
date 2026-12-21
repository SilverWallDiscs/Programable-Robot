package dev.silverwall.programmablerobot.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class ComputerBlockGeometryTest {
    @Test
    void lowerHalfUsesTheFullBaseFootprint() {
        assertBounds(ComputerBlockGeometry.shape(DoubleBlockHalf.LOWER, Direction.NORTH),
                new AABB(0, 0, 0, 1, 1, 1));
    }

    @Test
    void upperHalfTracksTheMonitorFootprintForEveryFacing() {
        assertBounds(ComputerBlockGeometry.shape(DoubleBlockHalf.UPPER, Direction.NORTH),
                new AABB(0, 0, 7.0 / 16.0, 1, 1, 1));
        assertBounds(ComputerBlockGeometry.shape(DoubleBlockHalf.UPPER, Direction.EAST),
                new AABB(0, 0, 0, 9.0 / 16.0, 1, 1));
        assertBounds(ComputerBlockGeometry.shape(DoubleBlockHalf.UPPER, Direction.SOUTH),
                new AABB(0, 0, 0, 1, 1, 9.0 / 16.0));
        assertBounds(ComputerBlockGeometry.shape(DoubleBlockHalf.UPPER, Direction.WEST),
                new AABB(7.0 / 16.0, 0, 0, 1, 1, 1));
    }

    @Test
    void upperAndLowerClicksResolveToTheSameBlockEntityPosition() {
        BlockPos lower = new BlockPos(12, 64, -4);
        assertEquals(lower, ComputerBlockGeometry.basePosition(lower, DoubleBlockHalf.LOWER));
        assertEquals(lower, ComputerBlockGeometry.basePosition(lower.above(), DoubleBlockHalf.UPPER));
    }

    @Test
    void placementFacesThePlayer() {
        assertEquals(Direction.SOUTH, ComputerBlockGeometry.placementFacing(Direction.NORTH));
        assertEquals(Direction.WEST, ComputerBlockGeometry.placementFacing(Direction.EAST));
        assertEquals(Direction.NORTH, ComputerBlockGeometry.placementFacing(Direction.SOUTH));
        assertEquals(Direction.EAST, ComputerBlockGeometry.placementFacing(Direction.WEST));
    }

    private static void assertBounds(net.minecraft.world.phys.shapes.VoxelShape shape, AABB expected) {
        List<AABB> boxes = shape.toAabbs();
        assertEquals(1, boxes.size());
        assertEquals(expected, boxes.getFirst());
    }
}
