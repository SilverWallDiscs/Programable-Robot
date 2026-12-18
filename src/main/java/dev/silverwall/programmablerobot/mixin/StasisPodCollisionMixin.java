package dev.silverwall.programmablerobot.mixin;

import dev.silverwall.programmablerobot.block.StasisPodBlock;
import dev.silverwall.programmablerobot.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/**
 * Supplies the pod's complete world-space collision geometry.
 *
 * A vanilla block collision lookup only visits block cells touched by the
 * entity's bounding box. The Stasis Pod extends several blocks beyond its
 * anchor, so returning a large local VoxelShape from the anchor misses parts
 * whenever the player is beside the anchor cell. This adds pod shapes whose
 * model bounds overlap the queried area, regardless of the side being touched.
 */
@Mixin(CollisionGetter.class)
public interface StasisPodCollisionMixin {
    @Inject(method = "getBlockCollisions", at = @At("RETURN"), cancellable = true)
    private void programmableRobot$includeAllControllerStationParts(
            Entity entity, AABB box, CallbackInfoReturnable<Iterable<VoxelShape>> cir) {
        CollisionGetter world = (CollisionGetter) (Object) this;

        // Invert the model's actual combined bounds to find every anchor
        // whose geometry can overlap this entity box, even outside the anchor cell.
        final double epsilon = 1.0E-5D;
        AABB localBounds = StasisPodBlock.getModelBounds(BlockPos.ZERO);
        int minX = net.minecraft.util.Mth.floor(box.minX - localBounds.maxX - epsilon);
        int minY = net.minecraft.util.Mth.floor(box.minY - localBounds.maxY - epsilon);
        int minZ = net.minecraft.util.Mth.floor(box.minZ - localBounds.maxZ - epsilon);
        int maxX = net.minecraft.util.Mth.floor(box.maxX - localBounds.minX + epsilon);
        int maxY = net.minecraft.util.Mth.floor(box.maxY - localBounds.minY + epsilon);
        int maxZ = net.minecraft.util.Mth.floor(box.maxZ - localBounds.minZ + epsilon);

        List<VoxelShape> additional = new ArrayList<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);
                    var state = world.getBlockState(cursor);
                    if (!state.is(ModBlocks.STASIS_POD)) continue;

                    for (VoxelShape shape : StasisPodBlock.getWorldCollisionShapes(cursor.immutable(), state)) {
                        if (shape.bounds().intersects(box)) additional.add(shape);
                    }
                }
            }
        }

        if (!additional.isEmpty()) {
            List<VoxelShape> combined = new ArrayList<>();
            for (VoxelShape shape : cir.getReturnValue()) combined.add(shape);
            combined.addAll(additional);
            cir.setReturnValue(combined);
        }
    }
}
