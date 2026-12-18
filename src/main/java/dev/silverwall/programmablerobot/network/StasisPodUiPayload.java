package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

public record StasisPodUiPayload(BlockPos pos, String mode, String robots, UUID robotId)
        implements CustomPacketPayload {
    public static final Type<StasisPodUiPayload> TYPE =
            new Type<>(ProgrammableRobot.id("stasis_pod_ui"));

    public static final StreamCodec<RegistryFriendlyByteBuf, StasisPodUiPayload> CODEC =
            StreamCodec.of((buffer, payload) -> {
                buffer.writeBlockPos(payload.pos());
                buffer.writeUtf(payload.mode(), 24);
                buffer.writeUtf(payload.robots(), 8192);
                buffer.writeUUID(payload.robotId());
            }, buffer -> new StasisPodUiPayload(
                    buffer.readBlockPos(), buffer.readUtf(24), buffer.readUtf(8192), buffer.readUUID()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
