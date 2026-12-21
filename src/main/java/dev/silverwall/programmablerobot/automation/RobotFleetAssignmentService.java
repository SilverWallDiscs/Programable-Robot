package dev.silverwall.programmablerobot.automation;

import java.util.Locale;
import java.util.UUID;

/**
 * Server-side orchestration for one target in a Fleet assignment.
 *
 * The Minecraft packet handler supplies adapters for profile persistence, leases,
 * workflow compilation/storage and runtime admission. Keeping the ordering here
 * makes the production delivery path independently testable.
 */
public final class RobotFleetAssignmentService {
    public enum Status {
        STARTED,
        DUPLICATE,
        SKIPPED,
        FAILED,
        ROLLBACK_FAILED
    }

    public record Result(Status status, String message) {
        public boolean started() {
            return status == Status.STARTED;
        }
    }

    public interface ProfileStore {
        String read();
        boolean persist(String profileJson);
    }

    public interface LeaseAccess {
        RobotFleetLeaseRegistry.Claim claim();
        void release();
    }

    public interface TargetAdapter<P> {
        RobotFleetAssignmentPolicy.Candidate candidate();
        P prepare();
        String previousWorkflow();
        String storedWorkflow(P prepared);
        boolean saveWorkflow(String document);
        boolean restoreWorkflow(String previousDocument);
        boolean start(P prepared, UUID fleetTaskId);
    }

    private RobotFleetAssignmentService() {}

    /**
     * Assigns one target. A successful runtime admission includes queued processes:
     * the exact Fleet lease is retained until the runtime ends or is cancelled.
     */
    public static <P> Result assign(UUID robotId, UUID ownerId, UUID requestId, UUID fleetTaskId,
                                    RobotFleetProfile.Role role,
                                    ProfileStore profileStore,
                                    LeaseAccess lease,
                                    TargetAdapter<P> target) {
        if (robotId == null || ownerId == null || requestId == null || fleetTaskId == null
                || role == null || profileStore == null || lease == null || target == null) {
            return failed("Assignment is missing required Fleet data.");
        }

        try {
            if (RobotFleetProfile.wasTaskDelivered(profileStore.read(), requestId, robotId)) {
                return new Result(Status.DUPLICATE,
                        "Duplicate assignment request ignored; this robot already received the task.");
            }
        } catch (RuntimeException exception) {
            return failed("Could not read Fleet delivery history: " + safeMessage(exception));
        }

        final RobotFleetLeaseRegistry.Claim claim;
        try {
            claim = lease.claim();
        } catch (RuntimeException exception) {
            return failed("Could not claim Fleet coordination lease: " + safeMessage(exception));
        }
        if (claim == null) {
            return failed("Fleet lease adapter returned no claim result.");
        }
        if (claim == RobotFleetLeaseRegistry.Claim.DUPLICATE) {
            return new Result(Status.DUPLICATE, "Duplicate assignment request ignored; this robot already holds the task.");
        }
        if (claim == RobotFleetLeaseRegistry.Claim.BUSY) {
            return new Result(Status.SKIPPED, "Skipped: another Fleet task currently holds this robot.");
        }

        boolean keepLease = false;
        try {
            RobotFleetAssignmentPolicy.Evaluation eligibility =
                    RobotFleetAssignmentPolicy.evaluate(role, target.candidate());
            if (!eligibility.eligible()) {
                String reason = eligibility.rejection().name().toLowerCase(Locale.ROOT).replace('_', ' ');
                return new Result(Status.SKIPPED,
                        "Skipped by role '" + safeText(role.name(), 32) + "': " + reason + ".");
            }

            final P prepared;
            try {
                prepared = target.prepare();
            } catch (RuntimeException exception) {
                return failed("Workflow rejected: " + safeMessage(exception));
            }

            final String previousWorkflow;
            final String storedWorkflow;
            try {
                previousWorkflow = target.previousWorkflow();
                storedWorkflow = target.storedWorkflow(prepared);
            } catch (RuntimeException exception) {
                return failed("Could not prepare target workspace: " + safeMessage(exception));
            }

            RobotFleetDeliveryTransaction.Result delivery =
                    RobotFleetDeliveryTransaction.execute(
                            profileStore.read(), requestId, robotId,
                            profileStore::persist,
                            () -> target.saveWorkflow(storedWorkflow),
                            () -> target.restoreWorkflow(previousWorkflow),
                            () -> target.start(prepared, fleetTaskId));

            if (delivery.started()) {
                keepLease = true;
                return new Result(Status.STARTED, delivery.message());
            }
            if (delivery.status() == RobotFleetDeliveryTransaction.Status.DUPLICATE) {
                return new Result(Status.DUPLICATE, delivery.message());
            }
            if (delivery.status() == RobotFleetDeliveryTransaction.Status.ROLLBACK_FAILED) {
                return new Result(Status.ROLLBACK_FAILED, delivery.message());
            }
            return failed(delivery.message());
        } catch (RuntimeException exception) {
            return failed("Assignment failed: " + safeMessage(exception));
        } finally {
            if (!keepLease) {
                try {
                    lease.release();
                } catch (RuntimeException ignored) {
                    // The lease expires automatically if an adapter cannot release it.
                }
            }
        }
    }

    private static Result failed(String message) {
        return new Result(Status.FAILED, message == null || message.isBlank()
                ? "Fleet assignment failed." : safeText(message, 220));
    }

    private static String safeMessage(RuntimeException exception) {
        if (exception == null) return "unknown error";
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName() : safeText(message, 160);
    }

    private static String safeText(String value, int maximum) {
        if (value == null) return "";
        String safe = value.replace('\r', ' ').replace('\n', ' ').replace('|', '/').strip();
        return safe.substring(0, Math.min(maximum, safe.length()));
    }
}
