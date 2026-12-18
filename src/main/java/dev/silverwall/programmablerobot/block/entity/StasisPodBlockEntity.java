package dev.silverwall.programmablerobot.block.entity;

import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.network.StasisPodUiPayload;
import dev.silverwall.programmablerobot.python.RobotPythonRuntime;
import dev.silverwall.programmablerobot.registry.ModBlocks;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.UUID;

public final class StasisPodBlockEntity extends BlockEntity {
    private UUID occupant;
    private UUID pendingRobot;
    private UUID activeRobot;
    private int linkDelay;
    private int returnDelay;
    private float openProgress = 1.0F;

    public StasisPodBlockEntity(BlockPos pos, BlockState state) {
        super(dev.silverwall.programmablerobot.registry.ModBlockEntities.STASIS_POD, pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, StasisPodBlockEntity pod) {
        float target = state.getValue(dev.silverwall.programmablerobot.block.StasisPodBlock.OPEN) ? 1.0F : 0.0F;
        if (pod.openProgress < target) pod.openProgress = Math.min(target, pod.openProgress + 0.1F);
        else if (pod.openProgress > target) pod.openProgress = Math.max(target, pod.openProgress - 0.1F);

        if (level.isClientSide() || !(level instanceof ServerLevel serverLevel)) return;

        if (pod.occupant != null) {
            ServerPlayer player = serverLevel.getServer().getPlayerList().getPlayer(pod.occupant);
            if (player == null || player.level() != serverLevel) {
                pod.clearSession(serverLevel, false);
                return;
            }

            // Keep the physical player body secured in the pod while the camera
            // is elsewhere. No collision shape is present inside the cradle.
            Vec3 anchor = pod.bodyAnchor();
            if (player.getCamera() == player || pod.activeRobot == null) {
                player.setNoGravity(true);
                player.setDeltaMovement(Vec3.ZERO);
                if (player.position().distanceToSqr(anchor) > 0.0025D) {
                    player.teleportTo(anchor.x, anchor.y, anchor.z);
                }
            }
        }

        if (pod.pendingRobot != null && pod.linkDelay > 0 && --pod.linkDelay == 0) {
            RobotEntity robot = pod.findRobot(serverLevel, pod.pendingRobot);
            ServerPlayer player = pod.occupant == null ? null :
                    serverLevel.getServer().getPlayerList().getPlayer(pod.occupant);
            if (robot == null || player == null || !robot.isRemoteControlledBy(player.getUUID())) {
                if (robot != null && player != null) robot.releaseRemoteControl(player.getUUID());
                pod.pendingRobot = null;
                pod.setOpen(true);
                if (player != null) pod.sendUi(player, "selector", pod.robotList(serverLevel), ZERO_UUID);
                return;
            }
            pod.pendingRobot = null;
            pod.activeRobot = robot.getUUID();
            player.setNoGravity(true);
            player.setDeltaMovement(Vec3.ZERO);
            player.setCamera(robot);
            pod.sendUi(player, "linked", "", robot.getUUID());
            pod.setChanged();
        }

        if (pod.returnDelay > 0 && --pod.returnDelay == 0 && pod.occupant != null) {
            ServerPlayer player = serverLevel.getServer().getPlayerList().getPlayer(pod.occupant);
            if (player != null) pod.sendUi(player, "selector", pod.robotList(serverLevel), ZERO_UUID);
        }
    }

    public float getOpenProgress(float partialTick) {
        return Math.max(0.0F, Math.min(1.0F, openProgress));
    }

    public void interact(ServerPlayer player) {
        if (level == null || level.isClientSide() || !(level instanceof ServerLevel serverLevel)) return;
        if (occupant != null && !occupant.equals(player.getUUID())) {
            player.displayClientMessage(Component.literal("This stasis pod is occupied."), true);
            return;
        }
        if (occupant == null) {
            occupant = player.getUUID();
            Vec3 anchor = bodyAnchor();
            player.teleportTo(anchor.x, anchor.y, anchor.z);
        }
        player.setNoGravity(true);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0.0F;
        setOpen(true);
        sendUi(player, "selector", robotList(serverLevel), ZERO_UUID);
        setChanged();
    }

    public void chooseRobot(ServerPlayer player, UUID robotId) {
        if (level == null || !(level instanceof ServerLevel serverLevel) ||
                occupant == null || !occupant.equals(player.getUUID()) || activeRobot != null ||
                pendingRobot != null) return;
        RobotEntity robot = findRobot(serverLevel, robotId);
        if (robot == null || robot.distanceToSqr(Vec3.atCenterOf(worldPosition)) > 40.0D * 40.0D ||
                !robot.tryBeginRemoteControl(player.getUUID())) {
            player.displayClientMessage(Component.literal("That robot is unavailable."), true);
            sendUi(player, "selector", robotList(serverLevel), ZERO_UUID);
            return;
        }

        RobotPythonRuntime.stop(robot);
        pendingRobot = robotId;
        linkDelay = 12;
        setOpen(false);
        sendUi(player, "linking", "", robotId);
        setChanged();
    }

    public void disconnect(ServerPlayer player) {
        if (level == null || !(level instanceof ServerLevel serverLevel) ||
                occupant == null || !occupant.equals(player.getUUID())) return;

        RobotEntity robot = activeRobot == null ? null : findRobot(serverLevel, activeRobot);
        if (robot != null) robot.releaseRemoteControl(player.getUUID());
        if (pendingRobot != null) {
            RobotEntity pending = findRobot(serverLevel, pendingRobot);
            if (pending != null) pending.releaseRemoteControl(player.getUUID());
        }
        pendingRobot = null;
        activeRobot = null;
        linkDelay = 0;
        player.setCamera(player);
        player.setNoGravity(true);
        player.setDeltaMovement(Vec3.ZERO);
        setOpen(true);
        returnDelay = 12;
        sendUi(player, "returning", "", ZERO_UUID);
        setChanged();
    }

    public void exit(ServerPlayer player) {
        if (level == null || !(level instanceof ServerLevel serverLevel) ||
                occupant == null || !occupant.equals(player.getUUID())) return;
        disconnect(player);
        RobotEntity active = activeRobot == null ? null : findRobot(serverLevel, activeRobot);
        if (active != null) active.releaseRemoteControl(player.getUUID());
        pendingRobot = null;
        activeRobot = null;
        player.setCamera(player);
        player.setNoGravity(false);
        player.setDeltaMovement(Vec3.ZERO);
        Vec3 exit = exitPosition();
        player.teleportTo(exit.x, exit.y, exit.z);
        occupant = null;
        returnDelay = 0;
        sendUi(player, "exited", "", ZERO_UUID);
        setOpen(true);
        setChanged();
    }

    public boolean isOccupiedBy(UUID playerId) {
        return occupant != null && occupant.equals(playerId);
    }

    public boolean isRemoteSession(UUID playerId, UUID robotId) {
        return occupant != null && occupant.equals(playerId) &&
                activeRobot != null && activeRobot.equals(robotId);
    }

    private void clearSession(ServerLevel serverLevel, boolean notify) {
        if (activeRobot != null) {
            RobotEntity robot = findRobot(serverLevel, activeRobot);
            if (robot != null && occupant != null) robot.releaseRemoteControl(occupant);
        }
        if (pendingRobot != null) {
            RobotEntity robot = findRobot(serverLevel, pendingRobot);
            if (robot != null && occupant != null) robot.releaseRemoteControl(occupant);
        }
        occupant = null;
        pendingRobot = null;
        activeRobot = null;
        linkDelay = 0;
        returnDelay = 0;
        setOpen(true);
        setChanged();
    }

    private Vec3 bodyAnchor() {
        Direction facing = getBlockState().getValue(dev.silverwall.programmablerobot.block.StasisPodBlock.FACING);
        double angle = Math.toRadians(-facing.toYRot());
        double localX = -3.5D / 16.0D;
        double localZ = 0.0D;
        double x = localX * Math.cos(angle) - localZ * Math.sin(angle);
        double z = localX * Math.sin(angle) + localZ * Math.cos(angle);
        return new Vec3(worldPosition.getX() + 0.5D + x,
                worldPosition.getY() + 11.0D / 16.0D,
                worldPosition.getZ() + 0.5D + z);
    }

    private Vec3 exitPosition() {
        Direction facing = getBlockState().getValue(dev.silverwall.programmablerobot.block.StasisPodBlock.FACING);
        return new Vec3(worldPosition.getX() + 0.5D + facing.getStepX() * 2.15D,
                worldPosition.getY() + 0.05D,
                worldPosition.getZ() + 0.5D + facing.getStepZ() * 2.15D);
    }

    private void setOpen(boolean open) {
        if (level == null) return;
        BlockState state = getBlockState();
        if (state.hasProperty(dev.silverwall.programmablerobot.block.StasisPodBlock.OPEN) &&
                state.getValue(dev.silverwall.programmablerobot.block.StasisPodBlock.OPEN) != open) {
            level.setBlock(worldPosition,
                    state.setValue(dev.silverwall.programmablerobot.block.StasisPodBlock.OPEN, open), 3);
        }
    }

    private RobotEntity findRobot(ServerLevel serverLevel, UUID id) {
        if (id == null) return null;
        return serverLevel.getEntitiesOfClass(RobotEntity.class,
                        new AABB(worldPosition).inflate(40.0D),
                        candidate -> candidate.isAlive() && candidate.getUUID().equals(id) &&
                                candidate.distanceToSqr(Vec3.atCenterOf(worldPosition)) <= 1600.0D)
                .stream().findFirst().orElse(null);
    }

    private String robotList(ServerLevel serverLevel) {
        StringBuilder result = new StringBuilder();
        serverLevel.getEntitiesOfClass(RobotEntity.class, new AABB(worldPosition).inflate(40.0D),
                        robot -> robot.isAlive() &&
                                robot.distanceToSqr(Vec3.atCenterOf(worldPosition)) <= 1600.0D)
                .stream()
                .sorted(Comparator.comparingDouble(robot -> robot.distanceToSqr(Vec3.atCenterOf(worldPosition))))
                .limit(48)
                .forEach(robot -> result.append(robot.getUUID()).append('|')
                        .append(robot.getRobotName().replace('|', ' '))
                        .append('|').append(robot.getBatteryLevel())
                        .append('|').append(Math.round(Math.sqrt(robot.distanceToSqr(Vec3.atCenterOf(worldPosition)))))
                        .append('\n'));
        return result.toString();
    }

    private void sendUi(ServerPlayer player, String mode, String robots, UUID robotId) {
        ServerPlayNetworking.send(player, new StasisPodUiPayload(worldPosition, mode, robots, robotId));
    }

    private static final UUID ZERO_UUID = new UUID(0L, 0L);
}
