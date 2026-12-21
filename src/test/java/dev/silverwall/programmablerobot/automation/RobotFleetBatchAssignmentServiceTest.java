package dev.silverwall.programmablerobot.automation;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class RobotFleetBatchAssignmentServiceTest {
    @Test
    void partialBatchFailureDoesNotBlockLaterTargetsAndSummaryMatchesOutcomes() {
        UUID duplicateId = UUID.randomUUID();
        UUID inaccessibleId = UUID.randomUUID();
        UUID failedId = UUID.randomUUID();
        UUID rollbackId = UUID.randomUUID();
        UUID successfulId = UUID.randomUUID();
        List<UUID> attempted = new ArrayList<>();

        RobotFleetBatchAssignmentService.Summary<UUID> summary =
                RobotFleetBatchAssignmentService.execute(
                        List.of("not-a-uuid", duplicateId.toString(), inaccessibleId.toString(),
                                failedId.toString(), rollbackId.toString(), successfulId.toString()),
                        id -> id.equals(duplicateId),
                        id -> id.equals(inaccessibleId) ? null : id,
                        (id, target) -> {
                            attempted.add(id);
                            if (id.equals(failedId)) {
                                return new RobotFleetAssignmentService.Result(
                                        RobotFleetAssignmentService.Status.FAILED, "runtime rejected");
                            }
                            if (id.equals(rollbackId)) {
                                return new RobotFleetAssignmentService.Result(
                                        RobotFleetAssignmentService.Status.ROLLBACK_FAILED, "critical rollback");
                            }
                            return new RobotFleetAssignmentService.Result(
                                    RobotFleetAssignmentService.Status.STARTED, "queued");
                        });

        assertEquals(1, summary.started());
        assertEquals(2, summary.skipped());
        assertEquals(1, summary.duplicates());
        assertEquals(2, summary.failed());
        assertEquals(6, summary.outcomes().size());
        assertEquals(List.of(failedId, rollbackId, successfulId), attempted);
        assertEquals(List.of(
                RobotFleetBatchAssignmentService.Status.SKIPPED,
                RobotFleetBatchAssignmentService.Status.DUPLICATE,
                RobotFleetBatchAssignmentService.Status.SKIPPED,
                RobotFleetBatchAssignmentService.Status.FAILED,
                RobotFleetBatchAssignmentService.Status.ROLLBACK_FAILED,
                RobotFleetBatchAssignmentService.Status.STARTED),
                summary.outcomes().stream().map(RobotFleetBatchAssignmentService.Outcome::status).toList());
        assertTrue(summary.outcomes().get(4).message().contains("critical rollback"));
    }

    @Test
    void exceptionsAreIsolatedPerRobotAndTheNextRobotStillRuns() {
        UUID brokenId = UUID.randomUUID();
        UUID healthyId = UUID.randomUUID();
        List<UUID> attempted = new ArrayList<>();

        RobotFleetBatchAssignmentService.Summary<UUID> summary =
                RobotFleetBatchAssignmentService.execute(
                        List.of(brokenId.toString(), healthyId.toString()),
                        id -> false,
                        id -> {
                            if (id.equals(brokenId)) {
                                throw new IllegalStateException("simulated target lookup failure");
                            }
                            return id;
                        },
                        (id, target) -> {
                            attempted.add(id);
                            return new RobotFleetAssignmentService.Result(
                                    RobotFleetAssignmentService.Status.STARTED, "started");
                        });

        assertEquals(1, summary.failed());
        assertEquals(1, summary.started());
        assertEquals(List.of(healthyId), attempted);
        assertTrue(summary.outcomes().get(0).message().contains("simulated target lookup failure"));
    }

    @Test
    void emptyGroupProducesAnEmptySummary() {
        RobotFleetBatchAssignmentService.Summary<Object> summary =
                RobotFleetBatchAssignmentService.execute(List.of(), id -> false, id -> null,
                        (id, target) -> null);

        assertEquals(0, summary.started());
        assertEquals(0, summary.skipped());
        assertEquals(0, summary.duplicates());
        assertEquals(0, summary.failed());
        assertTrue(summary.outcomes().isEmpty());
    }
}
