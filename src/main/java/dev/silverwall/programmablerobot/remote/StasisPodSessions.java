package dev.silverwall.programmablerobot.remote;

import dev.silverwall.programmablerobot.block.StasisPodBlock;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.network.StasisControlPayload;
import dev.silverwall.programmablerobot.network.StasisPodLinkPayload;
import dev.silverwall.programmablerobot.network.StasisPodOpenPayload;
import dev.silverwall.programmablerobot.python.RobotApi;
import dev.silverwall.programmablerobot.registry.ModBlocks;
import dev.silverwall.programmablerobot.registry.ModMenus;
import dev.silverwall.programmablerobot.upgrade.RobotUpgrade;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.Container;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Server-authoritative player bodies, pod occupancy and remote robot leases. */
public final class StasisPodSessions {
    private static final int RANGE = 40;

    private static int rangeFor(RobotEntity robot) {
        return robot != null && robot.hasUpgrade(RobotUpgrade.ANTENNA) ? 120 : RANGE;
    }

    private static boolean inRange(RobotEntity robot, BlockPos podPos) {
        return robot != null && robot.position().distanceToSqr(Vec3.atCenterOf(podPos))
                <= (double) rangeFor(robot) * rangeFor(robot);
    }
    private static final int FORWARD = 1;
    private static final int BACK = 2;
    private static final int LEFT = 4;
    private static final int RIGHT = 8;
    private static final int JUMP = 16;
    private static final int ATTACK = 32;
    private static final int USE = 64;
    private static final int DOWN = 128;

    private record PodKey(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension,
                          BlockPos pos) {}

    private static final class Session {
        private final ServerLevel level;
        private final BlockPos podPos;
        private final Vec3 originalPosition;
        private final float originalYaw;
        private final float originalPitch;
        private final Pose originalPose;
        private final boolean originalNoPhysics;
        private final boolean originalNoGravity;
        private final boolean originalInvulnerable;
        private final int originalFood;
        private final float originalSaturation;
        private int robotEntityId = -1;
        private int previousButtons;
        private boolean previousJetpackToggle;
        private long lastControlGameTime = Long.MIN_VALUE;

        private Session(ServerPlayer player, ServerLevel level, BlockPos podPos) {
            this.level = level;
            this.podPos = podPos.immutable();
            this.originalPosition = player.position();
            this.originalYaw = player.getYRot();
            this.originalPitch = player.getXRot();
            this.originalPose = player.getPose();
            this.originalNoPhysics = player.noPhysics;
            this.originalNoGravity = player.isNoGravity();
            this.originalInvulnerable = player.getAbilities().invulnerable;
            this.originalFood = player.getFoodData().getFoodLevel();
            this.originalSaturation = player.getFoodData().getSaturationLevel();
        }
    }

    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<PodKey, UUID> OCCUPANTS = new ConcurrentHashMap<>();

    private StasisPodSessions() {}

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(StasisPodSessions::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            Session session = SESSIONS.get(handler.player.getUUID());
            if (session != null) restore(handler.player, session, false);
        });
    }

    public static boolean enter(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (player.isSpectator() || SESSIONS.containsKey(player.getUUID()) ||
                !level.hasChunkAt(pos) || !level.getBlockState(pos).is(ModBlocks.STASIS_POD)) return false;
        var state = level.getBlockState(pos);
        if (!state.getValue(StasisPodBlock.OPEN)) return false;

        PodKey key = new PodKey(level.dimension(), pos.immutable());
        UUID owner = OCCUPANTS.putIfAbsent(key, player.getUUID());
        if (owner != null && !owner.equals(player.getUUID())) return false;

        player.closeContainer();
        Session session = new Session(player, level, pos);
        SESSIONS.put(player.getUUID(), session);
        player.stopRiding();
        player.setNoGravity(true);
        player.noPhysics = true;
        if (!player.getAbilities().invulnerable) {
            player.getAbilities().invulnerable = true;
            player.onUpdateAbilities();
        }
        player.setPose(Pose.STANDING);
        positionBody(player, session);
        showPodMenu(player, session);
        return true;
    }

    public static boolean reopen(ServerPlayer player, BlockPos pos) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null || session.robotEntityId >= 0 || !session.podPos.equals(pos) ||
                session.level != player.level()) return false;
        showPodMenu(player, session);
        return true;
    }

    public static boolean isRemoteRobot(Player player, RobotEntity robot) {
        if (player == null || robot == null) return false;
        Session session = SESSIONS.get(player.getUUID());
        return session != null && session.robotEntityId == robot.getId() &&
                session.level == robot.level() && robot.isRemoteControlledBy(player.getUUID());
    }

    /** True while the player's body is reserved by a Stasis Pod session. */
    public static boolean isPlayerInSession(Player player) {
        return player != null && SESSIONS.containsKey(player.getUUID());
    }

    public static void handleAction(ServerPlayer player, BlockPos pos, String action, int robotEntityId) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null || !session.podPos.equals(pos) || session.level != player.level() ||
                !session.level.hasChunkAt(pos) ||
                !session.level.getBlockState(pos).is(ModBlocks.STASIS_POD)) return;

        switch (action) {
            case "refresh" -> showPodMenu(player, session);
            case "connect" -> connect(player, session, robotEntityId);
            case "exit_control" -> returnToPod(player, true);
            case "exit_pod" -> {
                if (session.robotEntityId < 0) restore(player, session, true);
            }
            case "inventory" -> {
                RobotEntity robot = getControlledRobot(session);
                if (robot != null && robot.isRemoteControlledBy(player.getUUID())) {
                    ModMenus.openRemoteRobotMenu(player, robot);
                }
            }
            default -> { }
        }
    }

    public static void handleControl(ServerPlayer player, StasisControlPayload payload) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null || session.robotEntityId != payload.robotEntityId() ||
                session.level != player.level()) return;

        // The client sends at most one control packet every other tick. Ignore
        // duplicate packets in the same server tick to bound remote input work.
        long gameTime = session.level.getGameTime();
        if (session.lastControlGameTime == gameTime) return;
        session.lastControlGameTime = gameTime;

        RobotEntity robot = getControlledRobot(session);
        if (robot == null || robot.isRunning() || !robot.isRemoteControlledBy(player.getUUID())
                || !inRange(robot, session.podPos)) {
            returnToPod(player, true);
            return;
        }

        // The camera is client-owned. A server-side camera handoff would also
        // synchronize the player's body position with the robot's position.
        // The local client follows the robot without changing the player's entity.
        boolean jetpackTogglePressed = payload.toggleJetpack();
        if (jetpackTogglePressed && !session.previousJetpackToggle) {
            robot.setJetpackEnabled(!robot.isJetpackEnabled());
        }
        session.previousJetpackToggle = jetpackTogglePressed;

        float rawYaw = Float.isFinite(payload.yaw()) ? payload.yaw() : robot.getYRot();
        float rawPitch = Float.isFinite(payload.pitch()) ? payload.pitch() : robot.getXRot();
        float yaw = wrapDegrees(rawYaw);
        float pitch = Math.max(-90.0F, Math.min(90.0F, rawPitch));
        robot.setYRot(yaw);
        robot.setYHeadRot(yaw);
        robot.setYBodyRot(yaw);
        robot.setXRot(pitch);

        if (payload.openInventory()) {
            // Menus pause remote movement and prevent a held mining action from continuing underneath.
            robot.setRemoteControlInput(0.0F, 0.0F, false);
            if (robot.isMining()) robot.cancelRobotAction();
            session.previousButtons = 0;
            ModMenus.openRemoteRobotMenu(player, robot);
            return;
        }

        int buttons = payload.buttons() & (FORWARD | BACK | LEFT | RIGHT | JUMP | ATTACK | USE | DOWN);
        boolean attackPressed = (buttons & ATTACK) != 0;
        boolean attackWasPressed = (session.previousButtons & ATTACK) != 0;
        boolean usePressed = (buttons & USE) != 0;
        boolean jumpPressed = (buttons & JUMP) != 0;
        boolean downPressed = (buttons & DOWN) != 0;
        RobotApi api = new RobotApi(robot, session.level);

        try {
            if (attackPressed) {
                if (!attackWasPressed) {
                    // A click first attacks an entity; if there is none, it begins block mining.
                    if (!api.remoteAttackEntity()) api.remoteStartMining();
                } else if (!robot.isMining()) {
                    // Continue mining the next block while the mouse button remains held.
                    api.remoteStartMining();
                }
            } else if (attackWasPressed && robot.isMining()) {
                api.remoteStopMining();
            }

            if (usePressed && (session.previousButtons & USE) == 0) {
                if (!openRemoteContainer(player, robot)) {
                    api.remoteUse();
                }
            }
        } catch (RuntimeException exception) {
            robot.playTaskError();
        }

        float forward = ((buttons & FORWARD) != 0 ? 1.0F : 0.0F)
                - ((buttons & BACK) != 0 ? 1.0F : 0.0F);
        float strafe = ((buttons & LEFT) != 0 ? 1.0F : 0.0F)
                - ((buttons & RIGHT) != 0 ? 1.0F : 0.0F);
        robot.setRemoteControlInput(forward, strafe, jumpPressed, downPressed);
        session.previousButtons = buttons;
    }

    /** Releases the robot and returns the camera to the still-occupied pod. */
    public static void returnToPod(ServerPlayer player, boolean reopenSelector) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null) return;
        releaseRobot(player, session);
        player.closeContainer();
        player.setCamera(player);
        if (session.level.hasChunkAt(session.podPos)) {
            var state = session.level.getBlockState(session.podPos);
            if (state.is(ModBlocks.STASIS_POD)) {
                session.level.setBlock(session.podPos, state.setValue(StasisPodBlock.OPEN, true),
                        net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            }
        }
        restoreFood(player, session);
        positionBody(player, session);
        ServerPlayNetworking.send(player, new StasisPodLinkPayload(false, -1, reopenSelector));
        if (reopenSelector) showPodMenu(player, session);
    }

    private static void connect(ServerPlayer player, Session session, int entityId) {
        if (session.robotEntityId >= 0) return;
        var entity = session.level.getEntity(entityId);
        if (!(entity instanceof RobotEntity robot) || !robot.isAlive() ||
                robot.level() != session.level ||
                !inRange(robot, session.podPos) ||
                !robot.tryAcquireRemoteControl(player.getUUID())) {
            showPodMenu(player, session);
            return;
        }

        // tryAcquireRemoteControl() refuses a running program. Never stop one as a side effect
        // of opening a Stasis Pod session.
        robot.cancelRobotAction();
        robot.setRemoteControlInput(0.0F, 0.0F, false);
        session.robotEntityId = robot.getId();
        session.previousButtons = 0;
        var state = session.level.getBlockState(session.podPos);
        if (state.is(ModBlocks.STASIS_POD)) {
            session.level.setBlock(session.podPos, state.setValue(StasisPodBlock.OPEN, false),
                    net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
        session.previousJetpackToggle = false;
        ServerPlayNetworking.send(player, new StasisPodLinkPayload(true, robot.getId(), false));
    }

    /** Opens a looked-at block-entity inventory from the robot when its hand is empty. */
    private static boolean openRemoteContainer(ServerPlayer player, RobotEntity robot) {
        if (!robot.getRobotHand().isEmpty()) return false;

        Vec3 start = robot.getEyePosition();
        Vec3 end = start.add(robot.getLookAngle().scale(6.0D));
        BlockHitResult hit = robot.level().clip(new ClipContext(
                start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, robot
        ));
        if (hit.getType() != HitResult.Type.BLOCK) return false;

        BlockEntity blockEntity = robot.level().getBlockEntity(hit.getBlockPos());
        if (!(blockEntity instanceof Container container)) return false;
        return ModMenus.openRemoteContainerMenu(player, robot, hit.getBlockPos(), container);
    }

    private static void showPodMenu(ServerPlayer player, Session session) {
        if (session.robotEntityId >= 0) return;
        Vec3 center = Vec3.atCenterOf(session.podPos);
        var nearby = new ArrayList<>(session.level.getEntitiesOfClass(RobotEntity.class,
                new AABB(session.podPos).inflate(120.0D),
                robot -> robot.isAlive() && inRange(robot, session.podPos)
                        && robot.canAcquireRemoteControl(player.getUUID())));
        nearby.sort(Comparator.comparingDouble(robot -> robot.position().distanceToSqr(center)));

        StringBuilder roster = new StringBuilder();
        for (RobotEntity robot : nearby) {
            if (roster.length() > 7000) break;
            roster.append(robot.getId()).append('|')
                    .append(robot.getRobotName().replace('|', ' '))
                    .append('|').append(robot.getBatteryLevel())
                    .append('|').append(String.format(java.util.Locale.ROOT, "%.1f",
                            Math.sqrt(robot.position().distanceToSqr(center))))
                    .append('\n');
        }
        ServerPlayNetworking.send(player, new StasisPodOpenPayload(session.podPos, roster.toString()));
    }

    private static void tick(MinecraftServer server) {
        for (Map.Entry<UUID, Session> entry : SESSIONS.entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Session session = entry.getValue();
            if (player == null) continue;

            if (!player.isAlive() || session.level != player.level() ||
                    !session.level.hasChunkAt(session.podPos) ||
                    !session.level.getBlockState(session.podPos).is(ModBlocks.STASIS_POD)) {
                restore(player, session, true);
                continue;
            }

            player.setNoGravity(true);
            player.noPhysics = true;
            if (!player.getAbilities().invulnerable) {
                player.getAbilities().invulnerable = true;
                player.onUpdateAbilities();
            }
            player.setPose(Pose.STANDING);
            player.setDeltaMovement(Vec3.ZERO);
            positionBody(player, session, session.robotEntityId < 0);

            RobotEntity robot = getControlledRobot(session);
            if (session.robotEntityId >= 0 && robot != null) {
                // The vanilla hunger meter becomes the robot's battery meter while piloting.
                player.getFoodData().setFoodLevel(Math.max(0, Math.min(20,
                        Math.round(robot.getBatteryLevel() * 20.0F / robot.getBatteryCapacity()))));
                player.getFoodData().setSaturation(0.0F);
            }
            if (session.robotEntityId >= 0 &&
                    (robot == null || !robot.isAlive() || robot.getBatteryLevel() <= 1
                            || !inRange(robot, session.podPos))) {
                returnToPod(player, true);
            }
        }
    }

    private static void positionBody(ServerPlayer player, Session session) {
        positionBody(player, session, true);
    }

    private static void positionBody(ServerPlayer player, Session session, boolean updateRotation) {
        var state = session.level.getBlockState(session.podPos);
        Direction facing = state.hasProperty(StasisPodBlock.FACING)
                ? state.getValue(StasisPodBlock.FACING) : Direction.NORTH;

        // Exact Blockbench Steve_Position origin: [-3.5, 11, 0] pixels.
        double offsetX = -3.5D / 16.0D;
        double offsetZ = 0.0D;
        double rotatedX;
        double rotatedZ;
        switch (facing) {
            case EAST -> {
                rotatedX = offsetZ;
                rotatedZ = -offsetX;
            }
            case SOUTH -> {
                rotatedX = -offsetX;
                rotatedZ = -offsetZ;
            }
            case WEST -> {
                rotatedX = -offsetZ;
                rotatedZ = offsetX;
            }
            default -> {
                rotatedX = offsetX;
                rotatedZ = offsetZ;
            }
        }

        // Steve_Position is a feet locator. Sending a server teleport packet is
        // required here: setPos alone moves the server entity but does not reliably
        // synchronize the player's own client before the pod menu appears.
        double targetX = session.podPos.getX() + 0.5D + rotatedX;
        double targetY = session.podPos.getY() + 11.0D / 16.0D;
        double targetZ = session.podPos.getZ() + 0.5D + rotatedZ;
        float targetYaw = updateRotation ? StasisPodBlock.getOccupantYaw(facing) : player.getYRot();
        float targetPitch = updateRotation ? 0.0F : player.getXRot();

        Vec3 targetPosition = new Vec3(targetX, targetY, targetZ);
        boolean needsTeleport = player.position().distanceToSqr(targetPosition) > 1.0E-6D;
        if (updateRotation) {
            needsTeleport |= Math.abs(Mth.wrapDegrees(player.getYRot() - targetYaw)) > 0.1F
                    || Math.abs(player.getXRot() - targetPitch) > 0.1F;
        }

        if (needsTeleport && !player.teleportTo(
                session.level, targetX, targetY, targetZ, Set.of(), targetYaw, targetPitch, false)) {
            // Same-level fallback for unusual server implementations that reject
            // a no-op/same-dimension teleport while the player is immobilized.
            player.setPos(targetX, targetY, targetZ);
        }
        if (updateRotation) {
            player.setYRot(targetYaw);
            player.setYHeadRot(targetYaw);
            player.setYBodyRot(targetYaw);
            player.setXRot(targetPitch);
        }
        player.setDeltaMovement(Vec3.ZERO);
    }

    private static Direction movementDirection(float yaw, int buttons) {
        double radians = Math.toRadians(yaw);
        Direction forward = Direction.getNearest((int) Math.round(-Math.sin(radians)), 0, (int) Math.round(Math.cos(radians)), Direction.SOUTH);
        if ((buttons & FORWARD) != 0) return forward;
        if ((buttons & BACK) != 0) return forward.getOpposite();
        if ((buttons & LEFT) != 0) return forward.getCounterClockWise();
        if ((buttons & RIGHT) != 0) return forward.getClockWise();
        return null;
    }

    private static RobotEntity getControlledRobot(Session session) {
        if (session.robotEntityId < 0) return null;
        var entity = session.level.getEntity(session.robotEntityId);
        return entity instanceof RobotEntity robot ? robot : null;
    }

    private static void restoreFood(ServerPlayer player, Session session) {
        player.getFoodData().setFoodLevel(session.originalFood);
        player.getFoodData().setSaturation(session.originalSaturation);
    }

    private static void releaseRobot(ServerPlayer player, Session session) {
        RobotEntity robot = getControlledRobot(session);
        if (robot != null) {
            robot.releaseRemoteControl(player.getUUID());
        }
        session.robotEntityId = -1;
        session.previousButtons = 0;
        session.previousJetpackToggle = false;
    }

    private static void restore(ServerPlayer player, Session session, boolean notifyClient) {
        releaseRobot(player, session);
        player.closeContainer();
        player.setCamera(player);
        player.noPhysics = session.originalNoPhysics;
        player.setNoGravity(session.originalNoGravity);
        if (player.getAbilities().invulnerable != session.originalInvulnerable) {
            player.getAbilities().invulnerable = session.originalInvulnerable;
            player.onUpdateAbilities();
        }
        player.setPose(session.originalPose);
        player.setDeltaMovement(Vec3.ZERO);
        // A command or other mod may have moved the player to another dimension.
        // Restore the saved position only in the original level; never teleport a
        // player to stale coordinates in a different dimension.
        if (player.level() == session.level) {
            player.setPos(session.originalPosition.x, session.originalPosition.y, session.originalPosition.z);
            player.setYRot(session.originalYaw);
            player.setXRot(session.originalPitch);
            player.setYHeadRot(session.originalYaw);
            player.setYBodyRot(session.originalYaw);
        }
        restoreFood(player, session);

        OCCUPANTS.remove(new PodKey(session.level.dimension(), session.podPos), player.getUUID());
        if (session.level.hasChunkAt(session.podPos)) {
            var state = session.level.getBlockState(session.podPos);
            if (state.is(ModBlocks.STASIS_POD) && !state.getValue(StasisPodBlock.OPEN)) {
                session.level.setBlock(session.podPos, state.setValue(StasisPodBlock.OPEN, true),
                        net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            }
        }
        SESSIONS.remove(player.getUUID(), session);
        if (notifyClient) {
            ServerPlayNetworking.send(player, new StasisPodLinkPayload(false, -1, false));
        }
    }

    private static float wrapDegrees(float value) {
        float result = value % 360.0F;
        if (result >= 180.0F) result -= 360.0F;
        if (result < -180.0F) result += 360.0F;
        return result;
    }
}
