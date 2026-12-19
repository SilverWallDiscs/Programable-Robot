package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record StasisControlPayload(int robotEntityId, int buttons, float yaw, float pitch,
                                   boolean openInventory, boolean toggleJetpack) implements CustomPacketPayload {
    public static final Type<StasisControlPayload> TYPE =
            new Type<>(ProgrammableRobot.id("stasis_control"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StasisControlPayload> CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeVarInt(value.robotEntityId());
                buffer.writeVarInt(value.buttons());
                buffer.writeFloat(value.yaw());
                buffer.writeFloat(value.pitch());
                buffer.writeBoolean(value.openInventory());
                buffer.writeBoolean(value.toggleJetpack());
            },
            buffer -> new StasisControlPayload(buffer.readVarInt(), buffer.readVarInt(),
                    buffer.readFloat(), buffer.readFloat(), buffer.readBoolean(), buffer.readBoolean())
    );

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
