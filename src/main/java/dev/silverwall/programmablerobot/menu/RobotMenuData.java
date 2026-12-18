package dev.silverwall.programmablerobot.menu;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/** Opening data for a normal robot menu or a remote-control inventory view. */
public record RobotMenuData(int entityId, boolean remoteControl, BlockPos podPos) {
    public static final StreamCodec<RegistryFriendlyByteBuf, RobotMenuData> STREAM_CODEC =
            StreamCodec.of((buffer, value) -> {
                buffer.writeVarInt(value.entityId());
                buffer.writeBoolean(value.remoteControl());
                buffer.writeBlockPos(value.podPos());
            }, buffer -> new RobotMenuData(
                    buffer.readVarInt(), buffer.readBoolean(), buffer.readBlockPos()));
}
