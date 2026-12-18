package dev.silverwall.programmablerobot.menu;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Opening data sent to the client so the screen can find its robot entity. */
public record RobotMenuData(int entityId, boolean remoteMode) {
    public RobotMenuData(int entityId) {
        this(entityId, false);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, RobotMenuData> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, RobotMenuData::entityId,
                    ByteBufCodecs.BOOL, RobotMenuData::remoteMode,
                    RobotMenuData::new
            );
}
