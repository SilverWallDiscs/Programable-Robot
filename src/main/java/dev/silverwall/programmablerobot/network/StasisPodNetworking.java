package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.block.entity.StasisPodBlockEntity;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.registry.ModMenus;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;

public final class StasisPodNetworking {
    private StasisPodNetworking() {}

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(StasisPodActionPayload.TYPE, StasisPodActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RobotRemoteInputPayload.TYPE, RobotRemoteInputPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(StasisPodActionPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            if (!(player.level() instanceof ServerLevel level) ||
                    player.distanceToSqr(payload.pos().getX() + 0.5D, payload.pos().getY() + 0.5D,
                            payload.pos().getZ() + 0.5D) > 12.0D * 12.0D ||
                    !level.hasChunkAt(payload.pos()) ||
                    !(level.getBlockEntity(payload.pos()) instanceof StasisPodBlockEntity pod)) return;

            switch (payload.action()) {
                case "select" -> pod.chooseRobot(player, payload.robotId());
                case "disconnect" -> pod.disconnect(player);
                case "exit" -> pod.exit(player);
                case "inventory" -> {
                    RobotEntity robot = level.getEntitiesOfClass(RobotEntity.class,
                                    new AABB(payload.pos()).inflate(40.0D),
                                    candidate -> candidate.isAlive() &&
                                            candidate.getUUID().equals(payload.robotId()) &&
                                            candidate.isRemoteControlledBy(player.getUUID()))
                            .stream().findFirst().orElse(null);
                    if (robot != null) ModMenus.openRemoteRobotMenu(player, robot, payload.pos());
                }
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(RobotRemoteInputPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            if (!(player.level() instanceof ServerLevel level)) return;
            RobotEntity robot = level.getEntitiesOfClass(RobotEntity.class,
                            new AABB(player.blockPosition()).inflate(48.0D),
                            candidate -> candidate.isAlive() &&
                                    candidate.getUUID().equals(payload.robotId()) &&
                                    candidate.isRemoteControlledBy(player.getUUID()))
                    .stream().findFirst().orElse(null);
            if (robot == null) return;
            robot.acceptRemoteInput(player.getUUID(), payload.forward(), payload.strafe(),
                    payload.yaw(), payload.pitch(), payload.jump(), payload.attack(), payload.use());
        });
    }
}
