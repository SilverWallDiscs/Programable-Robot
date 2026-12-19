package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.remote.StasisPodSessions;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** Registers Stasis Pod interactions and its server-authoritative remote-control channel. */
public final class StasisPodNetworking {
    private StasisPodNetworking() {}

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(
                StasisPodActionPayload.TYPE, StasisPodActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                StasisControlPayload.TYPE, StasisControlPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                StasisPodOpenPayload.TYPE, StasisPodOpenPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                StasisPodLinkPayload.TYPE, StasisPodLinkPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(StasisPodActionPayload.TYPE, (payload, context) ->
                StasisPodSessions.handleAction(context.player(), payload.pos(),
                        payload.action(), payload.robotEntityId()));
        ServerPlayNetworking.registerGlobalReceiver(StasisControlPayload.TYPE, (payload, context) ->
                StasisPodSessions.handleControl(context.player(), payload));

        StasisPodSessions.register();
    }
}
