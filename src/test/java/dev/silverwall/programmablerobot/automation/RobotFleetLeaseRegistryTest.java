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
