package dev.silverwall.programmablerobot.mixin;

import net.minecraft.world.level.ClipContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes the ray shape mode so the extended pod hitboxes only participate
 * in player interaction targeting, not visual sight/camera clipping.
 */
@Mixin(ClipContext.class)
public interface StasisPodClipContextAccessor {
    @Accessor("block")
    ClipContext.Block programmableRobot$getBlockMode();
}
