package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record StasisPodActionPayload(BlockPos pos, String action, int robotEntityId)
        implements CustomPacketPayload {
    public static final Type<StasisPodActionPayload> TYPE =
            new Type<>(ProgrammableRobot.id("stasis_pod_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StasisPodActionPayload> CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeBlockPos(value.pos());
                buffer.writeUtf(value.action(), 24);
                buffer.writeVarInt(value.robotEntityId());
            },
            buffer -> new StasisPodActionPayload(buffer.readBlockPos(), buffer.readUtf(24), buffer.readVarInt())
    );

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
