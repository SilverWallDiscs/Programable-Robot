package dev.silverwall.programmablerobot.automation;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Small in-memory lease table. A new server process starts with an empty table by design. */
public final class RobotFleetLeaseRegistry {
    public enum Claim { ACQUIRED, DUPLICATE, BUSY }

    public record Lease(UUID robotId, UUID ownerId, UUID taskId, long expiresAt) {}

    private final Map<UUID, Lease> leases = new HashMap<>();

    public synchronized Claim acquire(UUID robotId, UUID ownerId, UUID taskId,
                                      long now, long durationTicks) {
        if (robotId == null || ownerId == null || taskId == null || durationTicks < 1) {
            throw new IllegalArgumentException("A lease requires robot, owner, task and positive duration.");
        }
        Lease current = leases.get(robotId);
        if (current != null && current.expiresAt() <= now) {
            leases.remove(robotId);
            current = null;
        }
        if (current != null) {
            if (current.ownerId().equals(ownerId) && current.taskId().equals(taskId)) return Claim.DUPLICATE;
            return Claim.BUSY;
        }
        leases.put(robotId, new Lease(robotId, ownerId, taskId, now + durationTicks));
        return Claim.ACQUIRED;
    }

    public synchronized boolean renew(UUID robotId, UUID ownerId, UUID taskId,
                                      long now, long durationTicks) {
        Lease current = leases.get(robotId);
        if (current == null || !current.ownerId().equals(ownerId) || !current.taskId().equals(taskId)
                || current.expiresAt() <= now || durationTicks < 1) return false;
        leases.put(robotId, new Lease(robotId, ownerId, taskId, now + durationTicks));
        return true;
    }

    /**
     * Renews only while the same owner/task pair still owns an active runtime process.
     * A stale tick cannot release a newer task's lease.
     */
    public synchronized boolean renewForActiveTask(UUID robotId, UUID ownerId, UUID taskId,
                                                   long now, long durationTicks,
                                                   boolean robotAlive, boolean taskActive) {
        Lease current = leases.get(robotId);
        if (current == null) return false;
        if (current.expiresAt() <= now) {
            leases.remove(robotId);
            return false;
        }
        if (!current.ownerId().equals(ownerId) || !current.taskId().equals(taskId)) return false;
        if (!robotAlive || !taskActive || durationTicks < 1) {
            leases.remove(robotId);
            return false;
        }
        leases.put(robotId, new Lease(robotId, ownerId, taskId, now + durationTicks));
        return true;
    }

    public synchronized boolean release(UUID robotId, UUID ownerId, UUID taskId) {
        Lease current = leases.get(robotId);
        if (current == null || !current.ownerId().equals(ownerId) || !current.taskId().equals(taskId)) {
            return false;
        }
        leases.remove(robotId);
        return true;
    }

    public synchronized void releaseRobot(UUID robotId) {
        if (robotId != null) leases.remove(robotId);
    }

    public synchronized void releaseOwnedBy(UUID ownerId) {
        if (ownerId != null) leases.values().removeIf(lease -> lease.ownerId().equals(ownerId));
    }

    public synchronized Lease get(UUID robotId, long now) {
        Lease current = leases.get(robotId);
        if (current != null && current.expiresAt() <= now) {
            leases.remove(robotId);
            return null;
        }
        return current;
    }

    public synchronized void clear() {
        leases.clear();
    }

    public synchronized int size() {
        return leases.size();
    }
}
