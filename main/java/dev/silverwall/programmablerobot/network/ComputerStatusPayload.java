package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Live robot status for the RobOS "Robot" window. The client asks for it with the
 * "status" computer action; the server answers with this compact snapshot.
 *
 * inv is "slot,item_id,count;" repeated, hand is "item_id,count" (empty when nothing is held)
 * and logTail holds the last few log lines separated by newlines.
 */
public record ComputerStatusPayload(
        BlockPos pos, String robotPath, String name, int battery, boolean running, boolean charging,
        int x, int y, int z, String facing, String hand, String inv, String logTail
) implements CustomPacketPayload {
    public static final Type<ComputerStatusPayload> TYPE =
            new Type<>(ProgrammableRobot.id("computer_status"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ComputerStatusPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeBlockPos(payload.pos());
                buffer.writeUtf(payload.robotPath(), 64);
                buffer.writeUtf(payload.name(), 64);
                buffer.writeVarInt(payload.battery());
                buffer.writeBoolean(payload.running());
                buffer.writeBoolean(payload.charging());
                buffer.writeInt(payload.x());
                buffer.writeInt(payload.y());
                buffer.writeInt(payload.z());
                buffer.writeUtf(payload.facing(), 16);
                buffer.writeUtf(payload.hand(), 96);
                buffer.writeUtf(payload.inv(), 2_048);
                buffer.writeUtf(payload.logTail(), 1_024);
            },
            buffer -> new ComputerStatusPayload(
                    buffer.readBlockPos(),
                    buffer.readUtf(64),
                    buffer.readUtf(64),
                    buffer.readVarInt(),
                    buffer.readBoolean(),
                    buffer.readBoolean(),
                    buffer.readInt(),
                    buffer.readInt(),
                    buffer.readInt(),
                    buffer.readUtf(16),
                    buffer.readUtf(96),
                    buffer.readUtf(2_048),
                    buffer.readUtf(1_024)
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
