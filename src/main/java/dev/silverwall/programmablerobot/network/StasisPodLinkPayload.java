package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record StasisPodLinkPayload(boolean linked, int robotEntityId, boolean showPodMenu)
        implements CustomPacketPayload {
    public static final Type<StasisPodLinkPayload> TYPE =
            new Type<>(ProgrammableRobot.id("stasis_pod_link"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StasisPodLinkPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, StasisPodLinkPayload::linked,
            ByteBufCodecs.VAR_INT, StasisPodLinkPayload::robotEntityId,
            ByteBufCodecs.BOOL, StasisPodLinkPayload::showPodMenu,
            StasisPodLinkPayload::new
    );

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
