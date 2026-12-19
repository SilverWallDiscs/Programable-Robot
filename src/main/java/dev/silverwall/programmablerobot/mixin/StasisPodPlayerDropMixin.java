package dev.silverwall.programmablerobot.mixin;

import dev.silverwall.programmablerobot.remote.StasisPodSessions;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Prevents Q from dropping the real player's selected item while inside a pod. */
@Mixin(ServerPlayer.class)
public abstract class StasisPodPlayerDropMixin {
    @Inject(method = "drop(Z)V", at = @At("HEAD"), cancellable = true)
    private void programmableRobot$blockPodOccupantDrop(boolean all, CallbackInfo ci) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (StasisPodSessions.isPlayerInSession(player)) {
            ci.cancel();
        }
    }
}
