package dev.silverwall.programmablerobot.mixin;

import dev.silverwall.programmablerobot.block.StasisPodBlock;
import dev.silverwall.programmablerobot.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * Extends the Controller Station's interaction target beyond its anchor block.
 * Vanilla only tests the shape of blocks traversed by the ray, so an oversized
 * VoxelShape on the anchor alone cannot make distant parts of a multiblock mesh
 * clickable. This adds the model's full bounds to the normal block raycast.
 */
@Mixin(BlockGetter.class)
public interface StasisPodExtendedRaycastMixin {
    @Inject(method = "clip", at = @At("RETURN"), cancellable = true)
    private void programmableRobot$includeControllerStationBounds(
            ClipContext context, CallbackInfoReturnable<BlockHitResult> cir) {
        BlockHitResult current = cir.getReturnValue();
        Vec3 from = context.getFrom();
        Vec3 to = context.getTo();
        double bestDistance = current == null ? Double.POSITIVE_INFINITY
                : from.distanceToSqr(current.getLocation());

        int minX = net.minecraft.util.Mth.floor(Math.min(from.x, to.x) - 3.0D);
        // A ray can hit the roof while the anchor block is several blocks below it.
        // Search down by the complete model height, not just one block around the ray.
        int minY = net.minecraft.util.Mth.floor(Math.min(from.y, to.y) - 4.25D);
        int minZ = net.minecraft.util.Mth.floor(Math.min(from.z, to.z) - 3.0D);
        int maxX = net.minecraft.util.Mth.floor(Math.max(from.x, to.x) + 3.0D);
        int maxY = net.minecraft.util.Mth.floor(Math.max(from.y, to.y));
        int maxZ = net.minecraft.util.Mth.floor(Math.max(from.z, to.z) + 3.0D);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);
                    BlockState state = ((BlockGetter) (Object) this).getBlockState(cursor);
                    if (!state.is(ModBlocks.STASIS_POD)) continue;

                    // The complete Blockbench mesh bounds around the anchor.
                    // The X/Z envelope is symmetric under all four horizontal facings.
                    BlockPos podPos = cursor.immutable();
                    AABB modelBounds = new AABB(
                            x - 1.5D, y, z - 1.5D,
                            x + 2.5D, y + 4.25D, z + 2.5D
                    );
                    Optional<Vec3> intersection = modelBounds.clip(from, to);
                    if (intersection.isEmpty()) continue;

                    Vec3 hit = intersection.get();
                    double distance = from.distanceToSqr(hit);
                    if (distance >= bestDistance) continue;

                    Vec3 ray = to.subtract(from);
                    Direction face = Direction.getNearest((int) Math.round(-ray.x), (int) Math.round(-ray.y), (int) Math.round(-ray.z), Direction.NORTH);
                    bestDistance = distance;
                    cir.setReturnValue(new BlockHitResult(hit, face, podPos, false));
                }
            }
        }
    }
}
