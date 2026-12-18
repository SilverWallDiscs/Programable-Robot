package dev.silverwall.programmablerobot.block;

import dev.silverwall.programmablerobot.remote.StasisPodSessions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;

/**
 * Large Blockbench Controller Station.
 *
 * Collision dimensions are measured from stasis_pod2.bbmodel (1 pixel = 1/16 block),
 * with the model's X/Z origin moved to the anchor block center. The player locator,
 * cradle, headset and hose are intentionally not solid collision parts.
 */
public final class StasisPodBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty OPEN = BooleanProperty.create("open");

    // Full base deck: Blockbench group "Base", X/Z [-23, 23], Y [0, 11.3].
    private static final double[][] BASE_COLLISION_BOXES = {
            {-15.0D, 0.0D, -15.0D, 31.0D, 11.3D, 31.0D},

            // Structural side pillar: group "Pillar", not the flexible hose.
            {-12.5D, 10.0D, 1.1D, -6.3D, 57.0D, 14.9D},

            // Fixed roof and inner ceiling: groups "Top_Cap" and "Ceiling".
            {-11.7D, 54.0D, -11.9D, 27.7D, 64.0D, 27.9D},
            {-6.0D, 53.4D, -6.0D, 22.0D, 54.0D, 22.0D}
    };

    // The eight actual panes in Blockbench group "Glass".
    // They are solid only while the Controller Station is closed.
    private static final double[][] CLOSED_GLASS_COLLISION_BOXES = {
            {1.538D, 10.0D, 22.8D, 14.462D, 54.0D, 23.6D},
            {13.8959D, 10.0D, 13.8959D, 23.6002D, 54.0D, 23.6002D},
            {22.8D, 10.0D, 1.538D, 23.6D, 54.0D, 14.462D},
            {13.8959D, 10.0D, -7.6002D, 23.6002D, 54.0D, 2.1042D},
            {1.538D, 10.0D, -7.6D, 14.462D, 54.0D, -6.8D},
            {-7.6002D, 10.0D, -7.6002D, 2.1042D, 54.0D, 2.1042D},
            {-7.6D, 10.0D, 1.538D, -6.8D, 54.0D, 14.462D},
            {-7.6002D, 10.0D, 13.8959D, 2.1042D, 54.0D, 23.6002D}
    };

    // Selection remains larger than the collision parts so every side of the
    // oversize model can be right-clicked, including its upper shell.
    private static final VoxelShape MODEL_SELECTION =
            Block.box(-24.0D, 0.0D, -24.0D, 40.0D, 68.0D, 40.0D);

    /**
     * Full world-space selection volume of the placed Blockbench station.
     * It is intentionally larger than the physical collision pieces.
     */
    public static AABB getModelBounds(BlockPos anchor) {
        return new AABB(
                anchor.getX() - 1.5D, anchor.getY(), anchor.getZ() - 1.5D,
                anchor.getX() + 2.5D, anchor.getY() + 4.25D, anchor.getZ() + 2.5D
        );
    }

    private static final Map<Direction, VoxelShape> OPEN_COLLISIONS = buildCollisionShapes(false);
    private static final Map<Direction, VoxelShape> CLOSED_COLLISIONS = buildCollisionShapes(true);

    public StasisPodBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH)
                .setValue(OPEN, true));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(OPEN, true);
    }

    @Override
    public StasisPodBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StasisPodBlockEntity(pos, state);
    }

    private InteractionResult activate(Level level, BlockPos pos, Player player) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.PASS;
        if (StasisPodSessions.reopen(serverPlayer, pos) ||
                StasisPodSessions.enter(serverPlayer, (ServerLevel) level, pos)) {
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.FAIL;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                Player player, BlockHitResult hitResult) {
        return activate(level, pos, player);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack itemStack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hitResult) {
        return activate(level, pos, player);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        // Keep the empty anchor model in the chunk model pass. The actual multi-block
        // mesh and its textures are submitted by StasisPodRenderer as a block entity.
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return MODEL_SELECTION;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                           CollisionContext context) {
        Map<Direction, VoxelShape> shapes = state.getValue(OPEN)
                ? OPEN_COLLISIONS : CLOSED_COLLISIONS;
        return shapes.getOrDefault(state.getValue(FACING), OPEN_COLLISIONS.get(Direction.NORTH));
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state) {
        return Shapes.empty();
    }

    private static Map<Direction, VoxelShape> buildCollisionShapes(boolean closed) {
        EnumMap<Direction, VoxelShape> result = new EnumMap<>(Direction.class);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            VoxelShape shape = Shapes.empty();
            for (double[] box : BASE_COLLISION_BOXES) {
                shape = Shapes.or(shape, rotatedBox(box, facing));
            }
            if (closed) {
                for (double[] box : CLOSED_GLASS_COLLISION_BOXES) {
                    shape = Shapes.or(shape, rotatedBox(box, facing));
                }
            }
            result.put(facing, shape);
        }
        return Map.copyOf(result);
    }

    /** Rotate the Blockbench-local AABB around the anchor center like the BER does. */
    private static VoxelShape rotatedBox(double[] box, Direction facing) {
        double minX = Double.POSITIVE_INFINITY;
        double minY = box[1];
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = box[4];
        double maxZ = Double.NEGATIVE_INFINITY;

        for (int x = 0; x < 2; x++) {
            for (int z = 0; z < 2; z++) {
                double px = x == 0 ? box[0] : box[3];
                double pz = z == 0 ? box[2] : box[5];
                double dx = px - 8.0D;
                double dz = pz - 8.0D;
                double rx;
                double rz;
                switch (facing) {
                    case EAST -> {
                        rx = 8.0D + dz;
                        rz = 8.0D - dx;
                    }
                    case SOUTH -> {
                        rx = 8.0D - dx;
                        rz = 8.0D - dz;
                    }
                    case WEST -> {
                        rx = 8.0D - dz;
                        rz = 8.0D + dx;
                    }
                    default -> {
                        rx = px;
                        rz = pz;
                    }
                }
                minX = Math.min(minX, rx);
                minZ = Math.min(minZ, rz);
                maxX = Math.max(maxX, rx);
                maxZ = Math.max(maxZ, rz);
            }
        }
        return Block.box(minX, minY, minZ, maxX, maxY, maxZ);
    }

    @Override
    protected BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> builder) {
        builder.add(FACING, OPEN);
    }
}
