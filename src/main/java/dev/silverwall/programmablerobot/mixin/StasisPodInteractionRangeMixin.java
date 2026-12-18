package dev.silverwall.programmablerobot.mixin;

import dev.silverwall.programmablerobot.block.StasisPodBlock;
import dev.silverwall.programmablerobot.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla measures block reach from the anchor block at the station's base.
 * For this multi-block structure, measure to the nearest point of its full
 * selection volume while retaining the player's configured interaction range.
 */
@Mixin(Player.class)
public abstract class StasisPodInteractionRangeMixin {
    @Inject(method = "isWithinBlockInteractionRange", at = @At("RETURN"), cancellable = true)
    private void programmableRobot$measureControllerStationBounds(
            BlockPos pos, double buffer, CallbackInfoReturnable<Boolean> cir) {
        Player player = (Player) (Object) this;
        if (!player.level().getBlockState(pos).is(ModBlocks.STASIS_POD)) return;

        double reach = Math.max(0.0D, player.blockInteractionRange() + buffer);
        double distanceSquared = StasisPodBlock.getModelBounds(pos)
                .distanceToSqr(player.getEyePosition());
        cir.setReturnValue(distanceSquared <= reach * reach + 1.0E-7D);
    }
}
