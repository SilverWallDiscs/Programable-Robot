package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Bounded JSON snapshot of robots and runtime admission state visible to one player. */
public record ComputerTaskManagerPayload(BlockPos pos, String snapshot) implements CustomPacketPayload {
    public static final int MAX_SNAPSHOT_CHARS = 16_384;

    public static final Type<ComputerTaskManagerPayload> TYPE =
            new Type<>(ProgrammableRobot.id("computer_task_manager"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ComputerTaskManagerPayload> CODEC =
            StreamCodec.of(
                    (buffer, payload) -> {
                        buffer.writeBlockPos(payload.pos());
                        String safe = payload.snapshot() == null ? "{}" : payload.snapshot();
                        buffer.writeUtf(safe.substring(0, Math.min(safe.length(), MAX_SNAPSHOT_CHARS)),
                                MAX_SNAPSHOT_CHARS);
                    },
                    buffer -> new ComputerTaskManagerPayload(
                            buffer.readBlockPos(), buffer.readUtf(MAX_SNAPSHOT_CHARS))
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
