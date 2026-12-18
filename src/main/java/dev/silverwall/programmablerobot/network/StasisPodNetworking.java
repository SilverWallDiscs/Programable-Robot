package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.registry.ModBlocks;
import dev.silverwall.programmablerobot.remote.StasisPodSessions;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;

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
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!level.getBlockState(hit.getBlockPos()).is(ModBlocks.STASIS_POD)) {
                return InteractionResult.PASS;
            }
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.FAIL;
            if (StasisPodSessions.reopen(serverPlayer, hit.getBlockPos())) {
                return InteractionResult.SUCCESS;
            }
            return StasisPodSessions.enter(serverPlayer,
                    (net.minecraft.server.level.ServerLevel) level, hit.getBlockPos())
                    ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        });
    }
}
