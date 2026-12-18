package dev.silverwall.programmablerobot.client.render;

import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.core.Direction;

public final class StasisPodRenderState extends BlockEntityRenderState {
    public boolean open;
    public Direction facing = Direction.NORTH;
}
