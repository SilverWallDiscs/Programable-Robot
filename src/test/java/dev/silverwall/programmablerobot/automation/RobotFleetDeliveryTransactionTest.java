package dev.silverwall.programmablerobot.automation;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class RobotFleetDeliveryTransactionTest {
    @Test
    void markerIsPersistedBeforeWorkflowAndRuntimeAndRemainsAfterSuccess() {
        UUID request = UUID.randomUUID();
        UUID robot = UUID.randomUUID();
        AtomicReference<String> storedProfile = new AtomicReference<>(RobotFleetProfile.EMPTY_JSON);
        AtomicInteger sequence = new AtomicInteger();

        RobotFleetDeliveryTransaction.Result result = RobotFleetDeliveryTransaction.execute(
                storedProfile.get(), request, robot, profile -> {
                    assertEquals(0, sequence.getAndIncrement());
                    storedProfile.set(profile);
                    return true;
                }, () -> {
                    assertEquals(1, sequence.getAndIncrement());
                    assertTrue(RobotFleetProfile.wasTaskDelivered(storedProfile.get(), request, robot));
                    return true;
                }, () -> {
                    fail("Workflow restoration must not run after a successful start.");
                    return false;
                }, () -> {
                    assertEquals(2, sequence.getAndIncrement());
                    return true;
                });

        assertTrue(result.started());
        assertEquals(RobotFleetDeliveryTransaction.Status.STARTED, result.status());
        assertTrue(RobotFleetProfile.wasTaskDelivered(storedProfile.get(), request, robot));
        assertEquals(3, sequence.get());
    }

    @Test
    void alreadyDeliveredTaskIsRejectedBeforeAnyMutation() {
        UUID request = UUID.randomUUID();
        UUID robot = UUID.randomUUID();
        String previous = RobotFleetProfile.recordTaskDelivery(
                RobotFleetProfile.EMPTY_JSON, request, robot);
        AtomicBoolean persisted = new AtomicBoolean();
        AtomicBoolean workflowTouched = new AtomicBoolean();
        AtomicBoolean restored = new AtomicBoolean();
        AtomicBoolean runtimeTouched = new AtomicBoolean();

        RobotFleetDeliveryTransaction.Result result = RobotFleetDeliveryTransaction.execute(
                previous, request, robot, profile -> {
                    persisted.set(true);
                    return true;
                }, () -> {
                    workflowTouched.set(true);
                    return true;
                }, () -> {
                    restored.set(true);
                    return true;
                }, () -> {
                    runtimeTouched.set(true);
                    return true;
                });

        assertEquals(RobotFleetDeliveryTransaction.Status.DUPLICATE, result.status());
        assertFalse(persisted.get());
        assertFalse(workflowTouched.get());
        assertFalse(restored.get());
        assertFalse(runtimeTouched.get());
    }

    @Test
    void profilePersistenceFailureDoesNotModifyWorkflowOrStartRuntime() {
        UUID request = UUID.randomUUID();
        UUID robot = UUID.randomUUID();
        AtomicBoolean workflowTouched = new AtomicBoolean();
        AtomicBoolean restoreTouched = new AtomicBoolean();
        AtomicBoolean runtimeTouched = new AtomicBoolean();

        RobotFleetDeliveryTransaction.Result result = RobotFleetDeliveryTransaction.execute(
                RobotFleetProfile.EMPTY_JSON, request, robot, profile -> false,
                () -> {
                    workflowTouched.set(true);
                    return true;
                }, () -> {
                    restoreTouched.set(true);
                    return true;
                }, () -> {
                    runtimeTouched.set(true);
                    return true;
                });

        assertEquals(RobotFleetDeliveryTransaction.Status.PROFILE_PERSIST_FAILED, result.status());
        assertFalse(workflowTouched.get());
        assertFalse(restoreTouched.get());
        assertFalse(runtimeTouched.get());
    }

    @Test
    void workflowSaveFailureRollsBackMarkerAndPreservesPreviousHistory() {
        UUID request = UUID.randomUUID();
        UUID robot = UUID.randomUUID();
        String previous = historyWithFullCapacity(robot);
        AtomicReference<String> stored = new AtomicReference<>(previous);
        AtomicBoolean restoreTouched = new AtomicBoolean();

        RobotFleetDeliveryTransaction.Result result = RobotFleetDeliveryTransaction.execute(
                previous, request, robot, profile -> {
                    stored.set(profile);
                    return true;
                }, () -> false, () -> {
                    restoreTouched.set(true);
                    return true;
                }, () -> {
                    fail("Runtime must not start after a save failure.");
                    return false;
                });

        assertEquals(RobotFleetDeliveryTransaction.Status.WORKFLOW_SAVE_FAILED, result.status());
        assertFalse(restoreTouched.get());
        assertEquals(RobotFleetProfile.serialize(RobotFleetProfile.parse(previous)), stored.get());
        assertFalse(RobotFleetProfile.wasTaskDelivered(stored.get(), request, robot));
        assertEquals(RobotFleetProfile.MAX_DELIVERED_TASKS,
                RobotFleetProfile.parse(stored.get()).deliveredTasks().size());
    }

    @Test
    void runtimeRejectionRestoresPreviousWorkflowAndDeliveryHistoryAndAllowsRetry() {
        UUID request = UUID.randomUUID();
        UUID robot = UUID.randomUUID();
        AtomicReference<String> stored = new AtomicReference<>(RobotFleetProfile.EMPTY_JSON);
        AtomicReference<String> workflow = new AtomicReference<>("old workflow");
        AtomicBoolean admit = new AtomicBoolean(false);

        RobotFleetDeliveryTransaction.Result rejected = RobotFleetDeliveryTransaction.execute(
                stored.get(), request, robot, profile -> {
                    stored.set(profile);
                    return true;
                }, () -> {
                    workflow.set("new workflow");
                    return true;
                }, () -> {
                    workflow.set("old workflow");
                    return true;
                }, admit::get);

        assertEquals(RobotFleetDeliveryTransaction.Status.RUNTIME_REJECTED, rejected.status());
        assertEquals("old workflow", workflow.get());
        assertFalse(RobotFleetProfile.wasTaskDelivered(stored.get(), request, robot));

        admit.set(true);
        RobotFleetDeliveryTransaction.Result retry = RobotFleetDeliveryTransaction.execute(
                stored.get(), request, robot, profile -> {
                    stored.set(profile);
                    return true;
                }, () -> {
                    workflow.set("new workflow");
                    return true;
                }, () -> {
                    workflow.set("old workflow");
                    return true;
                }, admit::get);

        assertTrue(retry.started());
        assertEquals("new workflow", workflow.get());
        assertTrue(RobotFleetProfile.wasTaskDelivered(stored.get(), request, robot));
    }

    @Test
    void perTargetFailureDoesNotBlockAnotherRobotInTheSameBatch() {
        UUID request = UUID.randomUUID();
        UUID failedRobot = UUID.randomUUID();
        UUID healthyRobot = UUID.randomUUID();
        AtomicReference<String> stored = new AtomicReference<>(RobotFleetProfile.EMPTY_JSON);

        RobotFleetDeliveryTransaction.Result failed = RobotFleetDeliveryTransaction.execute(
                stored.get(), request, failedRobot, profile -> {
                    stored.set(profile);
                    return true;
                }, () -> false, () -> true, () -> true);
        RobotFleetDeliveryTransaction.Result succeeded = RobotFleetDeliveryTransaction.execute(
                stored.get(), request, healthyRobot, profile -> {
                    stored.set(profile);
                    return true;
                }, () -> true, () -> true, () -> true);

        assertEquals(RobotFleetDeliveryTransaction.Status.WORKFLOW_SAVE_FAILED, failed.status());
        assertTrue(succeeded.started());
        assertFalse(RobotFleetProfile.wasTaskDelivered(stored.get(), request, failedRobot));
        assertTrue(RobotFleetProfile.wasTaskDelivered(stored.get(), request, healthyRobot));
    }

    @Test
    void runtimeExceptionRestoresPreviousWorkflowAndDeliveryMarker() {
        UUID request = UUID.randomUUID();
        UUID robot = UUID.randomUUID();
        AtomicReference<String> stored = new AtomicReference<>(RobotFleetProfile.EMPTY_JSON);
        AtomicReference<String> workflow = new AtomicReference<>("old workflow");

        RobotFleetDeliveryTransaction.Result result = RobotFleetDeliveryTransaction.execute(
                stored.get(), request, robot, profile -> {
                    stored.set(profile);
                    return true;
                }, () -> {
                    workflow.set("new workflow");
                    return true;
                }, () -> {
                    workflow.set("old workflow");
                    return true;
                }, () -> {
                    throw new IllegalStateException("simulated runtime failure");
                });

        assertEquals(RobotFleetDeliveryTransaction.Status.OPERATION_FAILED, result.status());
        assertEquals("old workflow", workflow.get());
        assertFalse(RobotFleetProfile.wasTaskDelivered(stored.get(), request, robot));
        assertTrue(result.message().contains("simulated runtime failure"));
    }

    @Test
    void failedRollbackIsReportedAsCritical() {
        UUID request = UUID.randomUUID();
        UUID robot = UUID.randomUUID();
        AtomicInteger writes = new AtomicInteger();

        RobotFleetDeliveryTransaction.Result result = RobotFleetDeliveryTransaction.execute(
                RobotFleetProfile.EMPTY_JSON, request, robot, profile -> writes.incrementAndGet() == 1,
                () -> false, () -> true, () -> true);

        assertEquals(RobotFleetDeliveryTransaction.Status.ROLLBACK_FAILED, result.status());
        assertEquals(2, writes.get());
    }

    @Test
    void failedWorkflowRestoreIsReportedAsCriticalEvenWhenMarkerRollbackSucceeds() {
        UUID request = UUID.randomUUID();
        UUID robot = UUID.randomUUID();
        AtomicReference<String> stored = new AtomicReference<>(RobotFleetProfile.EMPTY_JSON);

        RobotFleetDeliveryTransaction.Result result = RobotFleetDeliveryTransaction.execute(
                stored.get(), request, robot, profile -> {
                    stored.set(profile);
                    return true;
                }, () -> true, () -> false, () -> false);

        assertEquals(RobotFleetDeliveryTransaction.Status.ROLLBACK_FAILED, result.status());
        assertFalse(RobotFleetProfile.wasTaskDelivered(stored.get(), request, robot));
        assertTrue(result.message().contains("workflow restored=false"));
        assertTrue(result.message().contains("delivery marker restored=true"));
    }

    private static String historyWithFullCapacity(UUID robot) {
        String profile = RobotFleetProfile.EMPTY_JSON;
        for (int i = 0; i < RobotFleetProfile.MAX_DELIVERED_TASKS; i++) {
            profile = RobotFleetProfile.recordTaskDelivery(profile, UUID.randomUUID(), robot);
        }
        return profile;
    }
}
