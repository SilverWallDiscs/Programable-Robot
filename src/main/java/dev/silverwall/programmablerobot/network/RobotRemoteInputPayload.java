package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

public record RobotRemoteInputPayload(UUID robotId, float forward, float strafe,
                                      float yaw, float pitch, boolean jump,
                                      boolean attack, boolean use)
        implements CustomPacketPayload {
    public static final Type<RobotRemoteInputPayload> TYPE =
            new Type<>(ProgrammableRobot.id("robot_remote_input"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RobotRemoteInputPayload> CODEC =
            StreamCodec.of((buffer, payload) -> {
                buffer.writeUUID(payload.robotId());
                buffer.writeFloat(payload.forward());
                buffer.writeFloat(payload.strafe());
                buffer.writeFloat(payload.yaw());
                buffer.writeFloat(payload.pitch());
                buffer.writeBoolean(payload.jump());
                buffer.writeBoolean(payload.attack());
                buffer.writeBoolean(payload.use());
            }, buffer -> new RobotRemoteInputPayload(
                    buffer.readUUID(), buffer.readFloat(), buffer.readFloat(),
                    buffer.readFloat(), buffer.readFloat(), buffer.readBoolean(),
                    buffer.readBoolean(), buffer.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
