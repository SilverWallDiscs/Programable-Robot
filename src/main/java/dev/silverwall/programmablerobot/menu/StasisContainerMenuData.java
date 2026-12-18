package dev.silverwall.programmablerobot.menu;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/** Client opening data for a remote container linked to a robot. */
public record StasisContainerMenuData(int robotEntityId, BlockPos containerPos, int containerSize) {
    public static final StreamCodec<RegistryFriendlyByteBuf, StasisContainerMenuData> STREAM_CODEC =
            StreamCodec.of(
                    (buffer, value) -> {
                        buffer.writeVarInt(value.robotEntityId());
                        buffer.writeBlockPos(value.containerPos());
                        buffer.writeVarInt(value.containerSize());
                    },
                    buffer -> new StasisContainerMenuData(
                            buffer.readVarInt(), buffer.readBlockPos(), buffer.readVarInt())
            );
}
