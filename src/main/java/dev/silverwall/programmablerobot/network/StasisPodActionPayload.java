package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

public record StasisPodActionPayload(BlockPos pos, String action, UUID robotId)
        implements CustomPacketPayload {
    public static final Type<StasisPodActionPayload> TYPE =
            new Type<>(ProgrammableRobot.id("stasis_pod_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, StasisPodActionPayload> CODEC =
            StreamCodec.of((buffer, payload) -> {
                buffer.writeBlockPos(payload.pos());
                buffer.writeUtf(payload.action(), 24);
                buffer.writeUUID(payload.robotId());
            }, buffer -> new StasisPodActionPayload(
                    buffer.readBlockPos(), buffer.readUtf(24), buffer.readUUID()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
