package dev.silverwall.programmablerobot.client.render;

import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.core.Direction;

/** Interpolated Stasis Pod state, including its Blockbench open/close transition. */
public final class StasisPodRenderState extends BlockEntityRenderState {
    public boolean open;
    public Direction facing = Direction.NORTH;
    public float openProgress = 1.0F;
    public float animationStartProgress = 1.0F;
    public float animationTargetProgress = 1.0F;
    public double animationStartTime;
    public boolean animationInitialized;
}
