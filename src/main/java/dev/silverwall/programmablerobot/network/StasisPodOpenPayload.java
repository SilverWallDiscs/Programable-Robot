package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record StasisPodOpenPayload(BlockPos pos, String robots) implements CustomPacketPayload {
    public static final Type<StasisPodOpenPayload> TYPE =
            new Type<>(ProgrammableRobot.id("stasis_pod_open"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StasisPodOpenPayload> CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeBlockPos(value.pos());
                buffer.writeUtf(value.robots(), 8192);
            },
            buffer -> new StasisPodOpenPayload(buffer.readBlockPos(), buffer.readUtf(8192))
    );

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
