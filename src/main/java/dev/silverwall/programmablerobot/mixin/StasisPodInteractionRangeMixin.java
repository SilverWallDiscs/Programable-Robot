package dev.silverwall.programmablerobot.mixin;

import dev.silverwall.programmablerobot.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The Controller Station is a large multi-block model with its own ray target.
 * Do not reject its interaction because the actual anchor block is away from
 * the player's eye position; ordinary blocks retain vanilla reach validation.
 */
@Mixin(Player.class)
public abstract class StasisPodInteractionRangeMixin {
    @Inject(method = "isWithinBlockInteractionRange", at = @At("RETURN"), cancellable = true)
    private void programmableRobot$ignoreControllerStationReach(
            BlockPos pos, double buffer, CallbackInfoReturnable<Boolean> cir) {
        Player player = (Player) (Object) this;
        if (player.level().getBlockState(pos).is(ModBlocks.STASIS_POD)) {
            cir.setReturnValue(true);
        }
    }
}
