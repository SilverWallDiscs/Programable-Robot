package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server-authoritative execution, debugger state, bounded watches and execution history. */
public record ComputerFlowTracePayload(
        BlockPos pos,
        String file,
        String activeNodeId,
        String previousNodeId,
        String state,
        int line,
        String message,
        String suggestion,
        String breakpoints,
        String watches,
        String history
) implements CustomPacketPayload {
    public static final Type<ComputerFlowTracePayload> TYPE =
            new Type<>(ProgrammableRobot.id("computer_flow_trace"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ComputerFlowTracePayload> CODEC =
            StreamCodec.of(
                    (buffer, payload) -> {
                        buffer.writeBlockPos(payload.pos());
                        buffer.writeUtf(payload.file(), 128);
                        buffer.writeUtf(payload.activeNodeId(), 96);
                        buffer.writeUtf(payload.previousNodeId(), 96);
                        buffer.writeUtf(payload.state(), 16);
                        buffer.writeVarInt(Math.max(0, payload.line()));
                        buffer.writeUtf(payload.message(), 320);
                        buffer.writeUtf(payload.suggestion(), 320);
                        buffer.writeUtf(payload.breakpoints(), 4096);
                        buffer.writeUtf(payload.watches(), 2048);
                        buffer.writeUtf(payload.history(), 4096);
                    },
                    buffer -> new ComputerFlowTracePayload(
                            buffer.readBlockPos(),
                            buffer.readUtf(128),
                            buffer.readUtf(96),
                            buffer.readUtf(96),
                            buffer.readUtf(16),
                            buffer.readVarInt(),
                            buffer.readUtf(320),
                            buffer.readUtf(320),
                            buffer.readUtf(4096),
                            buffer.readUtf(2048),
                            buffer.readUtf(4096)
                    )
            );

    public ComputerFlowTracePayload {
        file = safe(file, 128);
        activeNodeId = safe(activeNodeId, 96);
        previousNodeId = safe(previousNodeId, 96);
        state = safe(state, 16);
        line = Math.max(0, line);
        message = safe(message, 320);
        suggestion = safe(suggestion, 320);
        breakpoints = safe(breakpoints, 4096);
        watches = safe(watches, 2048);
        history = safe(history, 4096);
    }

    private static String safe(String value, int maxLength) {
        if (value == null) return "";
        String normalized = value.replace('\r', ' ');
        return normalized.substring(0, Math.min(maxLength, normalized.length()));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
