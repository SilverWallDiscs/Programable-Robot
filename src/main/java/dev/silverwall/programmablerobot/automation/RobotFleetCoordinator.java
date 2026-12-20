package dev.silverwall.programmablerobot.automation;

import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.python.RobotPythonRuntime;
import net.minecraft.server.level.ServerLevel;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Minecraft adapter for short, renewable per-robot task leases. */
public final class RobotFleetCoordinator {
    private static final long LEASE_TICKS = 200L;
    private static final RobotFleetLeaseRegistry LEASES = new RobotFleetLeaseRegistry();

    private RobotFleetCoordinator() {}

    public static RobotFleetLeaseRegistry.Claim claim(ServerLevel level, RobotEntity robot,
                                                       UUID ownerId, UUID requestId) {
        if (level == null || robot == null || ownerId == null || requestId == null) {
            throw new IllegalArgumentException("Fleet task claim is missing an owner or robot.");
        }
        return LEASES.acquire(robot.getUUID(), ownerId, taskId(requestId, robot.getUUID()),
                level.getGameTime(), LEASE_TICKS);
    }

    public static UUID taskId(UUID requestId, UUID robotId) {
        String identity = requestId + ":" + robotId;
        return UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
    }

    public static void release(ServerLevel level, RobotEntity robot, UUID ownerId, UUID requestId) {
        if (level == null || robot == null || ownerId == null || requestId == null) return;
        LEASES.release(robot.getUUID(), ownerId, taskId(requestId, robot.getUUID()));
    }

    /** Called from each robot's server tick; running work renews its lease, completed work releases it. */
    public static void tick(RobotEntity robot) {
        if (robot == null || !(robot.level() instanceof ServerLevel level)) return;
        RobotFleetLeaseRegistry.Lease lease = LEASES.get(robot.getUUID(), level.getGameTime());
        if (lease == null) return;
        boolean activeTask = RobotPythonRuntime.isFleetTaskActive(
                robot, lease.ownerId(), lease.taskId());
        LEASES.renewForActiveTask(robot.getUUID(), lease.ownerId(), lease.taskId(),
                level.getGameTime(), LEASE_TICKS, robot.isAlive(), activeTask);
    }

    public static void releaseRobot(UUID robotId) {
        LEASES.releaseRobot(robotId);
    }

    public static void releaseOwnedBy(UUID ownerId) {
        LEASES.releaseOwnedBy(ownerId);
    }

    /** Server shutdown clears all transient leases; persisted robot programs remain untouched. */
    public static void clear() {
        LEASES.clear();
    }
}
