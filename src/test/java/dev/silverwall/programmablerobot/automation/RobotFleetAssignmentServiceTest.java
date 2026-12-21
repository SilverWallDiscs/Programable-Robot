package dev.silverwall.programmablerobot.automation;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class RobotFleetAssignmentServiceTest {
    private static final RobotFleetProfile.Role ROLE =
            new RobotFleetProfile.Role("General", 0, java.util.List.of(), false);

    @Test
    void acceptedQueuedRuntimeKeepsTheExactLease() {
        Harness h = new Harness();
        RobotFleetAssignmentService.Result result = h.assign(true, true);

        assertEquals(RobotFleetAssignmentService.Status.STARTED, result.status());
        assertTrue(RobotFleetProfile.wasTaskDelivered(h.profile, h.requestId, h.robotId));
        assertEquals(1, h.workflowSaves.get());
        assertEquals(1, h.starts.get());
        assertEquals(0, h.leaseReleases.get());
    }

    @Test
    void rejectedRuntimeRestoresWorkflowAndDeliveryHistoryAndReleasesLease() {
        Harness h = new Harness();
        h.workflow = "old workflow";
        RobotFleetAssignmentService.Result result = h.assign(true, false);

        assertEquals(RobotFleetAssignmentService.Status.FAILED, result.status());
        assertEquals("old workflow", h.workflow);
        assertFalse(RobotFleetProfile.wasTaskDelivered(h.profile, h.requestId, h.robotId));
        assertEquals(1, h.workflowRestores.get());
        assertEquals(1, h.leaseReleases.get());
    }

    @Test
    void eligibilitySkipDoesNotPersistOrStartAndReleasesLease() {
        Harness h = new Harness();
        h.candidate = new RobotFleetAssignmentPolicy.Candidate(
                true, true, false, false, false, 0, Set.of());
        RobotFleetProfile.Role batteryRole =
                new RobotFleetProfile.Role("Charged", 50, java.util.List.of(), false);

        RobotFleetAssignmentService.Result result = h.assign(batteryRole, true);

        assertEquals(RobotFleetAssignmentService.Status.SKIPPED, result.status());
        assertEquals(0, h.profileWrites.get());
        assertEquals(0, h.starts.get());
        assertEquals(1, h.leaseReleases.get());
    }

    @Test
    void duplicateDeliveryDoesNotClaimLeaseOrTouchWorkspace() {
        Harness h = new Harness();
        h.profile = RobotFleetProfile.recordTaskDelivery(h.profile, h.requestId, h.robotId);

        RobotFleetAssignmentService.Result result = h.assign(true, true);

        assertEquals(RobotFleetAssignmentService.Status.DUPLICATE, result.status());
        assertEquals(0, h.leaseClaims.get());
        assertEquals(0, h.workflowSaves.get());
        assertEquals(0, h.starts.get());
    }

    @Test
    void busyLeaseSkipsWithoutChangingProfileOrWorkspace() {
        Harness h = new Harness();
        h.claim = RobotFleetLeaseRegistry.Claim.BUSY;

        RobotFleetAssignmentService.Result result = h.assign(true, true);

        assertEquals(RobotFleetAssignmentService.Status.SKIPPED, result.status());
        assertEquals(RobotFleetProfile.EMPTY_JSON, h.profile);
        assertEquals(0, h.workflowSaves.get());
        assertEquals(0, h.starts.get());
        assertEquals(0, h.leaseReleases.get());
    }

    @Test
    void workflowSaveFailureRollsBackMarkerAndReleasesLease() {
        Harness h = new Harness();
        RobotFleetAssignmentService.Result result = h.assign(false, true);

        assertEquals(RobotFleetAssignmentService.Status.FAILED, result.status());
        assertFalse(RobotFleetProfile.wasTaskDelivered(h.profile, h.requestId, h.robotId));
        assertEquals(0, h.starts.get());
        assertEquals(0, h.workflowRestores.get());
        assertEquals(1, h.leaseReleases.get());
    }

    @Test
    void rollbackFailureRemainsVisibleAsCriticalStatus() {
        Harness h = new Harness();
        h.restoreWorkflowSuccess = false;

        RobotFleetAssignmentService.Result result = h.assign(true, false);

        assertEquals(RobotFleetAssignmentService.Status.ROLLBACK_FAILED, result.status());
        assertTrue(result.message().contains("Rollback failed"));
        assertEquals(1, h.leaseReleases.get());
    }


    @Test
    void duplicateLeaseIsPreservedWithoutTouchingProfileOrWorkspace() {
        Harness h = new Harness();
        h.claim = RobotFleetLeaseRegistry.Claim.DUPLICATE;

        RobotFleetAssignmentService.Result result = h.assign(true, true);

        assertEquals(RobotFleetAssignmentService.Status.DUPLICATE, result.status());
        assertEquals(1, h.leaseClaims.get());
        assertEquals(0, h.leaseReleases.get());
        assertEquals(0, h.profileWrites.get());
        assertEquals(0, h.workflowSaves.get());
        assertEquals(0, h.starts.get());
    }

    @Test
    void candidateEvaluationFailureReleasesLeaseWithoutPersistingDelivery() {
        Harness h = new Harness();
        h.candidateFailure = true;

        RobotFleetAssignmentService.Result result = h.assign(true, true);

        assertEquals(RobotFleetAssignmentService.Status.FAILED, result.status());
        assertFalse(RobotFleetProfile.wasTaskDelivered(h.profile, h.requestId, h.robotId));
        assertEquals(0, h.profileWrites.get());
        assertEquals(0, h.workflowSaves.get());
        assertEquals(0, h.starts.get());
        assertEquals(1, h.leaseReleases.get());
    }

    private static final class Harness {
        final UUID robotId = UUID.randomUUID();
        final UUID ownerId = UUID.randomUUID();
        final UUID requestId = UUID.randomUUID();
        final UUID taskId = UUID.randomUUID();
        String profile = RobotFleetProfile.EMPTY_JSON;
        String workflow = "previous";
        boolean saveWorkflow = true;
        boolean startRuntime = true;
        boolean restoreWorkflowSuccess = true;
        boolean candidateFailure;
        RobotFleetLeaseRegistry.Claim claim = RobotFleetLeaseRegistry.Claim.ACQUIRED;
        RobotFleetAssignmentPolicy.Candidate candidate = new RobotFleetAssignmentPolicy.Candidate(
                true, true, false, false, false, 100, Set.of());
        final AtomicInteger profileWrites = new AtomicInteger();
        final AtomicInteger leaseClaims = new AtomicInteger();
        final AtomicInteger leaseReleases = new AtomicInteger();
        final AtomicInteger workflowSaves = new AtomicInteger();
        final AtomicInteger workflowRestores = new AtomicInteger();
        final AtomicInteger starts = new AtomicInteger();

        RobotFleetAssignmentService.Result assign(boolean save, boolean start) {
            saveWorkflow = save;
            startRuntime = start;
            return assign(ROLE, save, start);
        }

        RobotFleetAssignmentService.Result assign(RobotFleetProfile.Role role, boolean save) {
            return assign(role, save, true);
        }

        RobotFleetAssignmentService.Result assign(RobotFleetProfile.Role role, boolean save, boolean start) {
            saveWorkflow = save;
            startRuntime = start;
            return RobotFleetAssignmentService.assign(robotId, ownerId, requestId, taskId, role,
                    new RobotFleetAssignmentService.ProfileStore() {
                        @Override public String read() { return profile; }
                        @Override public boolean persist(String value) {
                            profileWrites.incrementAndGet();
                            profile = value;
                            return true;
                        }
                    },
                    new RobotFleetAssignmentService.LeaseAccess() {
                        @Override public RobotFleetLeaseRegistry.Claim claim() {
                            leaseClaims.incrementAndGet();
                            return claim;
                        }
                        @Override public void release() { leaseReleases.incrementAndGet(); }
                    },
                    new RobotFleetAssignmentService.TargetAdapter<String>() {
                        @Override public RobotFleetAssignmentPolicy.Candidate candidate() {
                            if (candidateFailure) throw new IllegalStateException("simulated candidate failure");
                            return candidate;
                        }
                        @Override public String prepare() { return "prepared workflow"; }
                        @Override public String previousWorkflow() { return workflow; }
                        @Override public String storedWorkflow(String prepared) { return prepared; }
                        @Override public boolean saveWorkflow(String document) {
                            workflowSaves.incrementAndGet();
                            if (saveWorkflow) workflow = document;
                            return saveWorkflow;
                        }
                        @Override public boolean restoreWorkflow(String previousDocument) {
                            workflowRestores.incrementAndGet();
                            workflow = previousDocument;
                            return restoreWorkflowSuccess;
                        }
                        @Override public boolean start(String prepared, UUID fleetTaskId) {
                            starts.incrementAndGet();
                            return startRuntime;
                        }
                    });
        }
    }
}
