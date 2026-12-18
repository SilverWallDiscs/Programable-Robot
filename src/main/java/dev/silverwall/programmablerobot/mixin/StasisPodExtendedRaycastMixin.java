package dev.silverwall.programmablerobot.mixin;

import dev.silverwall.programmablerobot.block.StasisPodBlock;
import dev.silverwall.programmablerobot.mixin.StasisPodClipContextAccessor;
import dev.silverwall.programmablerobot.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * Extends the Controller Station's interaction target beyond its anchor block.
 * Vanilla only tests the shape of blocks traversed by the ray, so an oversized
 * VoxelShape on the anchor alone cannot make distant parts of a multiblock mesh
 * clickable. This ray-tests each generated collision box and returns the
 * nearest real surface, so empty gaps between separate model parts are not clickable.
 */
@Mixin(BlockGetter.class)
public interface StasisPodExtendedRaycastMixin {
    @Inject(method = "clip", at = @At("RETURN"), cancellable = true)
    private void programmableRobot$includeControllerStationCollisionBoxes(
            ClipContext context, CallbackInfoReturnable<BlockHitResult> cir) {
        // Camera positioning uses VISUAL raycasts so transparent pod glass does
        // not pull a third-person camera outside the capsule. Only OUTLINE is
        // a player interaction ray and should select the custom pod hitboxes.
        ClipContext.Block blockMode =
                ((StasisPodClipContextAccessor) (Object) context).programmableRobot$getBlockMode();
        if (blockMode != ClipContext.Block.OUTLINE) return;

        BlockHitResult current = cir.getReturnValue();
        Vec3 from = context.getFrom();
        Vec3 to = context.getTo();
        double bestDistance = current == null ? Double.POSITIVE_INFINITY
                : from.distanceToSqr(current.getLocation());

        // Derive candidate anchors from the real model bounds for every part
        // and every facing, rather than relying on approximate hard-coded extents.
        final double epsilon = 1.0E-5D;
        AABB localBounds = StasisPodBlock.getModelBounds(BlockPos.ZERO);
        int minX = net.minecraft.util.Mth.floor(Math.min(from.x, to.x) - localBounds.maxX - epsilon);
        int minY = net.minecraft.util.Mth.floor(Math.min(from.y, to.y) - localBounds.maxY - epsilon);
        int minZ = net.minecraft.util.Mth.floor(Math.min(from.z, to.z) - localBounds.maxZ - epsilon);
        int maxX = net.minecraft.util.Mth.floor(Math.max(from.x, to.x) - localBounds.minX + epsilon);
        int maxY = net.minecraft.util.Mth.floor(Math.max(from.y, to.y) - localBounds.minY + epsilon);
        int maxZ = net.minecraft.util.Mth.floor(Math.max(from.z, to.z) - localBounds.minZ + epsilon);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);
                    BlockState state = ((BlockGetter) (Object) this).getBlockState(cursor);
                    if (!state.is(ModBlocks.STASIS_POD)) continue;

                    BlockPos podPos = cursor.immutable();
                    // Ray-test each real collision box, not the large empty
                    // bounding rectangle around the entire Controller Station.
                    for (VoxelShape collisionShape : StasisPodBlock.getWorldCollisionShapes(podPos, state)) {
                        AABB collisionBounds = collisionShape.bounds();
                        Optional<Vec3> intersection = collisionBounds.clip(from, to);
                        if (intersection.isEmpty()) continue;

                        Vec3 hit = intersection.get();
                        double distance = from.distanceToSqr(hit);
                        if (distance >= bestDistance) continue;

                        Direction face = getHitFace(collisionBounds, hit);
                        bestDistance = distance;
                        cir.setReturnValue(new BlockHitResult(hit, face, podPos, false));
                    }
                }
            }
        }
    }

    /**
     * Determine the exact side touched by the ray/AABB intersection.
     * Using the largest ray component can misclassify shallow diagonal clicks
     * near edges. The intersection point lies on one of these six planes.
     */
    private static Direction getHitFace(AABB bounds, Vec3 hit) {
        Direction face = Direction.WEST;
        double nearest = Math.abs(hit.x - bounds.minX);

        double distance = Math.abs(hit.x - bounds.maxX);
        if (distance < nearest) {
            nearest = distance;
            face = Direction.EAST;
        }

        distance = Math.abs(hit.y - bounds.minY);
        if (distance < nearest) {
            nearest = distance;
            face = Direction.DOWN;
        }

        distance = Math.abs(hit.y - bounds.maxY);
        if (distance < nearest) {
            nearest = distance;
            face = Direction.UP;
        }

        distance = Math.abs(hit.z - bounds.minZ);
        if (distance < nearest) {
            nearest = distance;
            face = Direction.NORTH;
        }

        distance = Math.abs(hit.z - bounds.maxZ);
        if (distance < nearest) {
            face = Direction.SOUTH;
        }
        return face;
    }
}