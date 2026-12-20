package dev.silverwall.programmablerobot.automation;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class RobotFleetLifecycleTest {
    @Test
    void failedAdmissionRestoresWorkflowRollsBackDeliveryAndReleasesLeaseForRetry() {
        RobotFleetLeaseRegistry leases = new RobotFleetLeaseRegistry();
        UUID robot = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID request = UUID.randomUUID();
        UUID task = UUID.randomUUID();
        AtomicReference<String> profile = new AtomicReference<>(RobotFleetProfile.EMPTY_JSON);
        AtomicReference<String> workflow = new AtomicReference<>("previous workflow");

        assertEquals(RobotFleetLeaseRegistry.Claim.ACQUIRED,
                leases.acquire(robot, owner, task, 100, 200));

        RobotFleetDeliveryTransaction.Result rejected = RobotFleetDeliveryTransaction.execute(
                profile.get(), request, robot, value -> {
                    profile.set(value);
                    return true;
                }, () -> {
                    workflow.set("assigned workflow");
                    return true;
                }, () -> {
                    workflow.set("previous workflow");
                    return true;
                }, () -> false);

        assertEquals(RobotFleetDeliveryTransaction.Status.RUNTIME_REJECTED, rejected.status());
        assertEquals("previous workflow", workflow.get());
        assertFalse(RobotFleetProfile.wasTaskDelivered(profile.get(), request, robot));
        assertTrue(leases.release(robot, owner, task));

        assertEquals(RobotFleetLeaseRegistry.Claim.ACQUIRED,
                leases.acquire(robot, owner, task, 101, 200));
        RobotFleetDeliveryTransaction.Result retried = RobotFleetDeliveryTransaction.execute(
                profile.get(), request, robot, value -> {
                    profile.set(value);
                    return true;
                }, () -> {
                    workflow.set("assigned workflow");
                    return true;
                }, () -> {
                    workflow.set("previous workflow");
                    return true;
                }, () -> true);

        assertTrue(retried.started());
        assertEquals("assigned workflow", workflow.get());
        assertTrue(RobotFleetProfile.wasTaskDelivered(profile.get(), request, robot));
    }

    @Test
    void acceptedQueuedTaskKeepsItsLeaseUntilTheExactTaskIsCancelled() {
        RobotFleetLeaseRegistry leases = new RobotFleetLeaseRegistry();
        UUID robot = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID request = UUID.randomUUID();
        UUID task = UUID.randomUUID();
        AtomicReference<String> profile = new AtomicReference<>(RobotFleetProfile.EMPTY_JSON);

        assertEquals(RobotFleetLeaseRegistry.Claim.ACQUIRED,
                leases.acquire(robot, owner, task, 0, 200));
        RobotFleetDeliveryTransaction.Result accepted = RobotFleetDeliveryTransaction.execute(
                profile.get(), request, robot, value -> {
                    profile.set(value);
                    return true;
                }, () -> true, () -> true, () -> true);

        assertTrue(accepted.started());
        assertTrue(leases.renewForActiveTask(robot, owner, task, 20, 200, true, true));
        assertNotNull(leases.get(robot, 21));

        // Cancellation removes the matching process; the next authoritative tick releases its lease.
        assertFalse(leases.renewForActiveTask(robot, owner, task, 22, 200, true, false));
        assertNull(leases.get(robot, 23));

        RobotFleetDeliveryTransaction.Result replay = RobotFleetDeliveryTransaction.execute(
                profile.get(), request, robot, value -> fail("Duplicate must not rewrite profile"),
                () -> fail("Duplicate must not save workflow"),
                () -> fail("Duplicate must not restore workflow"),
                () -> fail("Duplicate must not start runtime"));
        assertEquals(RobotFleetDeliveryTransaction.Status.DUPLICATE, replay.status());
    }

    @Test
    void staleFleetTaskCannotAffectNewOwnerLeaseAfterTheOldRunEnds() {
        RobotFleetLeaseRegistry leases = new RobotFleetLeaseRegistry();
        UUID robot = UUID.randomUUID();
        UUID oldOwner = UUID.randomUUID();
        UUID oldTask = UUID.randomUUID();
        UUID newOwner = UUID.randomUUID();
        UUID newTask = UUID.randomUUID();

        assertEquals(RobotFleetLeaseRegistry.Claim.ACQUIRED,
                leases.acquire(robot, newOwner, newTask, 50, 200));

        assertFalse(leases.renewForActiveTask(robot, oldOwner, oldTask,
                60, 200, true, false));
        RobotFleetLeaseRegistry.Lease retained = leases.get(robot, 61);
        assertNotNull(retained);
        assertEquals(newOwner, retained.ownerId());
        assertEquals(newTask, retained.taskId());
        assertEquals(250, retained.expiresAt());
    }
}
