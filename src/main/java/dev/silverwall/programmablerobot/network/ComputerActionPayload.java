package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record ComputerActionPayload(BlockPos pos, String action, String file, String code) implements CustomPacketPayload {
    public static final Type<ComputerActionPayload> TYPE =
            new Type<>(ProgrammableRobot.id("computer_action"));

    // debug_breakpoints is currently the longest action identifier (17 characters).
    public static final int MAX_ACTION_LENGTH = 32;

    public static final StreamCodec<RegistryFriendlyByteBuf, ComputerActionPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeBlockPos(payload.pos());
                buffer.writeUtf(payload.action(), MAX_ACTION_LENGTH);
                buffer.writeUtf(payload.file(), 128);
                buffer.writeUtf(payload.code(), 1_048_576);
            },
            buffer -> new ComputerActionPayload(
                    buffer.readBlockPos(),
                    buffer.readUtf(MAX_ACTION_LENGTH),
                    buffer.readUtf(128),
                    buffer.readUtf(1_048_576)
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
