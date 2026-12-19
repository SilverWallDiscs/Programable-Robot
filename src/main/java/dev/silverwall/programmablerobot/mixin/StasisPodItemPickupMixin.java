package dev.silverwall.programmablerobot.mixin;

import dev.silverwall.programmablerobot.remote.StasisPodSessions;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Prevents the stationary pod occupant from racing the robot for dropped items. */
@Mixin(ItemEntity.class)
public abstract class StasisPodItemPickupMixin {
    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void programmableRobot$blockPodOccupantPickup(Player player, CallbackInfo ci) {
        if (StasisPodSessions.isPlayerInSession(player)) {
            ci.cancel();
        }
    }
}
