package dev.silverwall.programmablerobot.block;

import dev.silverwall.programmablerobot.remote.StasisPodSessions;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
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

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Large Blockbench Controller Station.
 *
 * Collision dimensions are measured from stasis_pod2.bbmodel (1 pixel = 1/16 block),
 * with the same model-space origin and pivots used by the world renderer. Every
 * exported cube (including cradle, headset, hose and glass while closed) gets a
 * collision box; the live Steve_Position locator is not a physical model part.
 */
public final class StasisPodBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty OPEN = BooleanProperty.create("open");

    /**
     * Collision boxes are generated from every cube in the original Blockbench
     * model. The open state omits retracted glass; the closed state includes it.
     */
    private static final List<double[]> OPEN_COLLISION_BOXES =
            loadCollisionBoxes("/assets/programmable_robot/blockbench_runtime/stasis_pod_collision_open.json");
    private static final List<double[]> CLOSED_COLLISION_BOXES =
            loadCollisionBoxes("/assets/programmable_robot/blockbench_runtime/stasis_pod_collision_closed.json");

    // Keep each Blockbench cube as an independent shape. Combining 120+ boxes
    // with Shapes.or builds a huge voxel grid (over 100 boundaries per axis)
    // during class initialization and can stall or exhaust memory at startup.
    private static final Map<Direction, List<VoxelShape>> OPEN_COLLISIONS =
            buildCollisionShapes(OPEN_COLLISION_BOXES);
    private static final Map<Direction, List<VoxelShape>> CLOSED_COLLISIONS =
            buildCollisionShapes(CLOSED_COLLISION_BOXES);
    private static final AABB MODEL_BOUNDS = calculateModelBounds();

    /** Full world-space bounds derived from every rendered model cube and facing. */
    public static AABB getModelBounds(BlockPos anchor) {
        return MODEL_BOUNDS.move(anchor.getX(), anchor.getY(), anchor.getZ());
    }

    private static AABB calculateModelBounds() {
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        for (Map<Direction, List<VoxelShape>> stateShapes : List.of(OPEN_COLLISIONS, CLOSED_COLLISIONS)) {
            for (List<VoxelShape> facingShapes : stateShapes.values()) {
                for (VoxelShape shape : facingShapes) {
                    AABB bounds = shape.bounds();
                    minX = Math.min(minX, bounds.minX);
                    minY = Math.min(minY, bounds.minY);
                    minZ = Math.min(minZ, bounds.minZ);
                    maxX = Math.max(maxX, bounds.maxX);
                    maxY = Math.max(maxY, bounds.maxY);
                    maxZ = Math.max(maxZ, bounds.maxZ);
                }
            }
        }
        if (!Double.isFinite(minX) || !Double.isFinite(maxX)) {
            throw new ExceptionInInitializerError("Stasis Pod collision model has no bounds");
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    public static List<VoxelShape> getWorldCollisionShapes(BlockPos anchor, BlockState state) {
        Map<Direction, List<VoxelShape>> states = state.getValue(OPEN) ? OPEN_COLLISIONS : CLOSED_COLLISIONS;
        List<VoxelShape> localShapes = states.getOrDefault(
                state.getValue(FACING), OPEN_COLLISIONS.get(Direction.NORTH));
        List<VoxelShape> worldShapes = new ArrayList<>(localShapes.size());
        for (VoxelShape shape : localShapes) {
            worldShapes.add(shape.move(anchor.getX(), anchor.getY(), anchor.getZ()));
        }
        return worldShapes;
    }

    private static List<double[]> loadCollisionBoxes(String resource) {
        try (InputStream stream = StasisPodBlock.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IllegalStateException("Missing Stasis Pod collision data: " + resource);
            JsonArray root = JsonParser.parseReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonArray();
            List<double[]> boxes = new ArrayList<>(root.size());
            for (JsonElement element : root) {
                JsonArray box = element.getAsJsonArray();
                if (box.size() != 6) throw new IllegalStateException("Invalid Stasis Pod collision box");
                double[] values = new double[6];
                for (int i = 0; i < 6; i++) values[i] = box.get(i).getAsDouble();
                if (values[0] >= values[3] || values[1] >= values[4] || values[2] >= values[5]) {
                    throw new IllegalStateException("Degenerate Stasis Pod collision box");
                }
                boxes.add(values);
            }
            if (boxes.isEmpty()) throw new IllegalStateException("Empty Stasis Pod collision data: " + resource);
            return List.copyOf(boxes);
        } catch (Exception exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }
    /**
     * Yaw for the operator's visible body, matching the Blockbench
     * Steve_Position locator after the pod's horizontal model rotation.
     */
    public static float getOccupantYaw(Direction facing) {
        // The Blockbench locator's NORTH/SOUTH orientation is reversed relative
        // to the model's horizontal rotation. EAST/WEST already match the base yaw.
        float yaw = facing.toYRot() - 90.0F;
        return facing.getAxis() == Direction.Axis.Z ? yaw + 180.0F : yaw;
    }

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
        // The raycast mixin targets the actual generated collision boxes.
        // An overall model AABB here would make empty gaps clickable.
        return Shapes.empty();
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                           CollisionContext context) {
        // Full model collision is added in world space by StasisPodCollisionMixin.
        return Shapes.empty();
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state) {
        return Shapes.empty();
    }

    private static Map<Direction, List<VoxelShape>> buildCollisionShapes(List<double[]> boxes) {
        EnumMap<Direction, List<VoxelShape>> result = new EnumMap<>(Direction.class);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            List<VoxelShape> shapes = new ArrayList<>(boxes.size());
            for (double[] box : boxes) {
                shapes.add(rotatedBox(box, facing));
            }
            result.put(facing, List.copyOf(shapes));
        }
        return Map.copyOf(result);
    }

    /** Rotate a Blockbench collision AABB around the block center like the BER. */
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
                    case EAST -> { rx = 8.0D + dz; rz = 8.0D - dx; }
                    case SOUTH -> { rx = 8.0D - dx; rz = 8.0D - dz; }
                    case WEST -> { rx = 8.0D - dz; rz = 8.0D + dx; }
                    default -> { rx = px; rz = pz; }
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
