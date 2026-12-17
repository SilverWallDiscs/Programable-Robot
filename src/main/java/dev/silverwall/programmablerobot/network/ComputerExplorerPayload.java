package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record ComputerExplorerPayload(BlockPos pos, String entries) implements CustomPacketPayload {
    public static final Type<ComputerExplorerPayload> TYPE =
            new Type<>(ProgrammableRobot.id("computer_explorer"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ComputerExplorerPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeBlockPos(payload.pos());
                buffer.writeUtf(payload.entries(), 8_192);
            },
            buffer -> new ComputerExplorerPayload(buffer.readBlockPos(), buffer.readUtf(8_192))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
