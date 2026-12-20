package dev.silverwall.programmablerobot.automation;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RobotFleetLeaseRegistryTest {
    @Test
    void allowsOneOwnerAndPreventsConflictingTasks() {
        RobotFleetLeaseRegistry registry = new RobotFleetLeaseRegistry();
        UUID robot = UUID.randomUUID(), owner = UUID.randomUUID();
        UUID taskA = UUID.randomUUID(), taskB = UUID.randomUUID();

        assertEquals(RobotFleetLeaseRegistry.Claim.ACQUIRED,
                registry.acquire(robot, owner, taskA, 100, 20));
        assertEquals(RobotFleetLeaseRegistry.Claim.DUPLICATE,
                registry.acquire(robot, owner, taskA, 101, 20));
        assertEquals(RobotFleetLeaseRegistry.Claim.BUSY,
                registry.acquire(robot, owner, taskB, 101, 20));
    }

    @Test
    void leaseExpiresAndCanBeClaimedByAnotherTask() {
        RobotFleetLeaseRegistry registry = new RobotFleetLeaseRegistry();
        UUID robot = UUID.randomUUID(), owner = UUID.randomUUID();
        UUID taskA = UUID.randomUUID(), taskB = UUID.randomUUID();

        registry.acquire(robot, owner, taskA, 10, 5);
        assertEquals(RobotFleetLeaseRegistry.Claim.ACQUIRED,
                registry.acquire(robot, owner, taskB, 15, 5));
    }

    @Test
    void renewalRequiresExactOwnerAndTaskAndRestartStartsClean() {
        RobotFleetLeaseRegistry running = new RobotFleetLeaseRegistry();
        UUID robot = UUID.randomUUID(), owner = UUID.randomUUID();
        UUID task = UUID.randomUUID();
        running.acquire(robot, owner, task, 0, 5);

        assertFalse(running.renew(robot, UUID.randomUUID(), task, 1, 10));
        assertTrue(running.renew(robot, owner, task, 1, 10));
        assertEquals(1, running.size());

        RobotFleetLeaseRegistry afterRestart = new RobotFleetLeaseRegistry();
        assertNull(afterRestart.get(robot, 2));
        assertEquals(0, afterRestart.size());
    }

    @Test
    void restartClearsTransientLeaseButPersistentDeliveryStillBlocksReplay() {
        RobotFleetLeaseRegistry beforeRestart = new RobotFleetLeaseRegistry();
        UUID robot = UUID.randomUUID(), owner = UUID.randomUUID();
        UUID task = UUID.randomUUID(), request = UUID.randomUUID();
        assertEquals(RobotFleetLeaseRegistry.Claim.ACQUIRED,
                beforeRestart.acquire(robot, owner, task, 10, 200));

        String savedProfile = RobotFleetProfile.recordTaskDelivery(
                RobotFleetProfile.EMPTY_JSON, request, robot);

        RobotFleetLeaseRegistry afterRestart = new RobotFleetLeaseRegistry();
        assertNull(afterRestart.get(robot, 11));
        String restoredProfile = RobotFleetProfile.serialize(RobotFleetProfile.parse(savedProfile));
        assertTrue(RobotFleetProfile.wasTaskDelivered(restoredProfile, request, robot));
        assertEquals(restoredProfile,
                RobotFleetProfile.recordTaskDelivery(restoredProfile, request, robot));
    }

    @Test
    void periodicRenewalKeepsAnActiveFleetTaskAliveBeyondItsOriginalLease() {
        RobotFleetLeaseRegistry registry = new RobotFleetLeaseRegistry();
        UUID robot = UUID.randomUUID(), owner = UUID.randomUUID(), task = UUID.randomUUID();

        assertEquals(RobotFleetLeaseRegistry.Claim.ACQUIRED,
                registry.acquire(robot, owner, task, 0, 200));

        // A server tick renews the 200-tick lease every 20 ticks in this simulation.
        for (long tick = 20; tick <= 1_000; tick += 20) {
            assertTrue(registry.renewForActiveTask(robot, owner, task, tick, 200, true, true));
        }

        RobotFleetLeaseRegistry.Lease lease = registry.get(robot, 1_100);
        assertNotNull(lease);
        assertEquals(1_200, lease.expiresAt());
    }

    @Test
    void inactiveExactFleetRunReleasesItsLeaseAndAllowsRetry() {
        RobotFleetLeaseRegistry registry = new RobotFleetLeaseRegistry();
        UUID robot = UUID.randomUUID(), owner = UUID.randomUUID();
        UUID oldTask = UUID.randomUUID(), nextTask = UUID.randomUUID();
        assertEquals(RobotFleetLeaseRegistry.Claim.ACQUIRED,
                registry.acquire(robot, owner, oldTask, 100, 200));

        assertFalse(registry.renewForActiveTask(robot, owner, oldTask,
                120, 200, true, false));
        assertNull(registry.get(robot, 121));
        assertEquals(RobotFleetLeaseRegistry.Claim.ACQUIRED,
                registry.acquire(robot, owner, nextTask, 121, 200));
    }

    @Test
    void deadRobotReleasesLeaseEvenWhenRuntimeTaskStillAppearsActive() {
        RobotFleetLeaseRegistry registry = new RobotFleetLeaseRegistry();
        UUID robot = UUID.randomUUID(), owner = UUID.randomUUID(), task = UUID.randomUUID();
        assertEquals(RobotFleetLeaseRegistry.Claim.ACQUIRED,
                registry.acquire(robot, owner, task, 0, 200));

        assertFalse(registry.renewForActiveTask(robot, owner, task,
                20, 200, false, true));
        assertNull(registry.get(robot, 21));
    }

    @Test
    void staleTickCannotReleaseOrRenewAReplacementTaskLease() {
        RobotFleetLeaseRegistry registry = new RobotFleetLeaseRegistry();
        UUID robot = UUID.randomUUID(), owner = UUID.randomUUID();
        UUID oldTask = UUID.randomUUID(), newOwner = UUID.randomUUID(), newTask = UUID.randomUUID();
        assertEquals(RobotFleetLeaseRegistry.Claim.ACQUIRED,
                registry.acquire(robot, newOwner, newTask, 0, 200));

        assertFalse(registry.renewForActiveTask(robot, owner, oldTask,
                20, 200, true, true));
        RobotFleetLeaseRegistry.Lease lease = registry.get(robot, 21);
        assertNotNull(lease);
        assertEquals(newOwner, lease.ownerId());
        assertEquals(newTask, lease.taskId());
        assertEquals(200, lease.expiresAt());
    }

    @Test
    void entityUnloadReleasesItsLeaseWithoutTouchingOtherRobots() {
        RobotFleetLeaseRegistry registry = new RobotFleetLeaseRegistry();
        UUID firstRobot = UUID.randomUUID(), secondRobot = UUID.randomUUID();
        UUID owner = UUID.randomUUID(), firstTask = UUID.randomUUID(), secondTask = UUID.randomUUID();
        registry.acquire(firstRobot, owner, firstTask, 0, 100);
        registry.acquire(secondRobot, owner, secondTask, 0, 100);

        registry.releaseRobot(firstRobot);

        assertNull(registry.get(firstRobot, 1));
        assertNotNull(registry.get(secondRobot, 1));
        assertEquals(1, registry.size());
    }

    @Test
    void releaseIsOwnerAndTaskScoped() {
        RobotFleetLeaseRegistry registry = new RobotFleetLeaseRegistry();
        UUID robot = UUID.randomUUID(), owner = UUID.randomUUID(), task = UUID.randomUUID();
        registry.acquire(robot, owner, task, 0, 100);
        assertFalse(registry.release(robot, UUID.randomUUID(), task));
        assertTrue(registry.release(robot, owner, task));
        assertEquals(0, registry.size());
    }
}
