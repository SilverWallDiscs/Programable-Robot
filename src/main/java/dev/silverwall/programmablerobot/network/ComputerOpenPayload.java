package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record ComputerOpenPayload(BlockPos pos, String file, String content, String status, String entries) implements CustomPacketPayload {
    public static final Type<ComputerOpenPayload> TYPE =
            new Type<>(ProgrammableRobot.id("computer_open"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ComputerOpenPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeBlockPos(payload.pos());
                buffer.writeUtf(payload.file(), 128);
                buffer.writeUtf(payload.content(), 1_048_576);
                buffer.writeUtf(payload.status(), 240);
                buffer.writeUtf(payload.entries(), 8_192);
            },
            buffer -> new ComputerOpenPayload(
                    buffer.readBlockPos(),
                    buffer.readUtf(128),
                    buffer.readUtf(1_048_576),
                    buffer.readUtf(240),
                    buffer.readUtf(8_192)
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
