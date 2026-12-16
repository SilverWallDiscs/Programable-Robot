package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record ComputerDiagnosticPayload(
        BlockPos pos, String file, int line, String message, int revision
) implements CustomPacketPayload {
    public static final Type<ComputerDiagnosticPayload> TYPE =
            new Type<>(ProgrammableRobot.id("computer_diagnostic"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ComputerDiagnosticPayload> CODEC =
            StreamCodec.of(
                    (buffer, payload) -> {
                        buffer.writeBlockPos(payload.pos());
                        buffer.writeUtf(payload.file(), 128);
                        buffer.writeVarInt(payload.line());
                        buffer.writeUtf(payload.message(), 240);
                        buffer.writeInt(payload.revision());
                    },
                    buffer -> new ComputerDiagnosticPayload(
                            buffer.readBlockPos(),
                            buffer.readUtf(128),
                            buffer.readVarInt(),
                            buffer.readUtf(240),
                            buffer.readInt()
                    )
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
