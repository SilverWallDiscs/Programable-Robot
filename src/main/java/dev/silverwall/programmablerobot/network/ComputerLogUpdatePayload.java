package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Updates an already-open log viewer without treating new log lines as a request
 * to open the computer screen.
 */
public record ComputerLogUpdatePayload(
        BlockPos pos, String file, String content, String status, String entries
) implements CustomPacketPayload {
    public static final Type<ComputerLogUpdatePayload> TYPE =
            new Type<>(ProgrammableRobot.id("computer_log_update"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ComputerLogUpdatePayload> CODEC =
            StreamCodec.of(
                    (buffer, payload) -> {
                        buffer.writeBlockPos(payload.pos());
                        buffer.writeUtf(payload.file(), 128);
                        buffer.writeUtf(payload.content(), 32_768);
                        buffer.writeUtf(payload.status(), 240);
                        buffer.writeUtf(payload.entries(), 8_192);
                    },
                    buffer -> new ComputerLogUpdatePayload(
                            buffer.readBlockPos(),
                            buffer.readUtf(128),
                            buffer.readUtf(32_768),
                            buffer.readUtf(240),
                            buffer.readUtf(8_192)
                    )
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
