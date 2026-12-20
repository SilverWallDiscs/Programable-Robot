package dev.silverwall.programmablerobot.automation;

import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Transaction boundary for one Fleet target.
 *
 * The idempotency marker is committed before changing the target workspace. Any later failure
 * restores the target workflow and the exact previous profile, including bounded history entries.
 */
public final class RobotFleetDeliveryTransaction {
    public enum Status {
        STARTED,
        DUPLICATE,
        PROFILE_PERSIST_FAILED,
        WORKFLOW_SAVE_FAILED,
        RUNTIME_REJECTED,
        OPERATION_FAILED,
        ROLLBACK_FAILED
    }

    public record Result(Status status, String message) {
        public boolean started() {
            return status == Status.STARTED;
        }
    }

    private RobotFleetDeliveryTransaction() {}

    public static Result execute(String rawProfile, UUID requestId, UUID robotId,
                                 Predicate<String> persistProfile,
                                 BooleanSupplier saveWorkflow,
                                 BooleanSupplier restoreWorkflow,
                                 BooleanSupplier startRuntime) {
        if (requestId == null || robotId == null || persistProfile == null
                || saveWorkflow == null || restoreWorkflow == null || startRuntime == null) {
            throw new IllegalArgumentException("Fleet delivery transaction is missing required inputs.");
        }

        final String previousProfile;
        final String committedProfile;
        try {
            previousProfile = RobotFleetProfile.serialize(RobotFleetProfile.parse(rawProfile));
            if (RobotFleetProfile.wasTaskDelivered(previousProfile, requestId, robotId)) {
                return new Result(Status.DUPLICATE,
                        "Duplicate assignment request ignored; this robot already received the task.");
            }
            committedProfile = RobotFleetProfile.recordTaskDelivery(previousProfile, requestId, robotId);
        } catch (RuntimeException exception) {
            return new Result(Status.OPERATION_FAILED,
                    "Failed: invalid Fleet profile: " + safeMessage(exception));
        }

        boolean workflowSaveAttempted = false;
        try {
            if (!persistProfile.test(committedProfile)) {
                return new Result(Status.PROFILE_PERSIST_FAILED,
                        "Failed: the computer could not persist the delivery marker.");
            }
            workflowSaveAttempted = true;
            if (!saveWorkflow.getAsBoolean()) {
                return rollback(Status.WORKFLOW_SAVE_FAILED,
                        "Failed: workflow could not be saved to robot storage.",
                        false, previousProfile, committedProfile, requestId, robotId,
                        persistProfile, restoreWorkflow);
            }
            if (!startRuntime.getAsBoolean()) {
                return rollback(Status.RUNTIME_REJECTED,
                        "Runtime admission failed; previous workflow and delivery marker were restored.",
                        true, previousProfile, committedProfile, requestId, robotId,
                        persistProfile, restoreWorkflow);
            }
            return new Result(Status.STARTED, "Fleet workflow started.");
        } catch (RuntimeException exception) {
            return rollback(Status.OPERATION_FAILED,
                    "Assignment operation failed: " + safeMessage(exception),
                    workflowSaveAttempted, previousProfile, committedProfile, requestId, robotId,
                    persistProfile, restoreWorkflow);
        }
    }

    private static Result rollback(Status originalStatus, String originalMessage,
                                   boolean restoreWorkflow,
                                   String previousProfile, String committedProfile,
                                   UUID requestId, UUID robotId,
                                   Predicate<String> persistProfile,
                                   BooleanSupplier restoreWorkflowAction) {
        boolean workflowRestored = !restoreWorkflow;
        if (restoreWorkflow) {
            try {
                workflowRestored = restoreWorkflowAction.getAsBoolean();
            } catch (RuntimeException ignored) {
                workflowRestored = false;
            }
        }

        boolean profileRestored = false;
        try {
            String restoredProfile = RobotFleetProfile.rollbackTaskDelivery(
                    committedProfile, previousProfile, requestId, robotId);
            profileRestored = persistProfile.test(restoredProfile);
        } catch (RuntimeException ignored) {
            // Report the rollback failure below; callers must treat this as a critical condition.
        }

        if (workflowRestored && profileRestored) {
            return new Result(originalStatus, originalMessage);
        }
        return new Result(Status.ROLLBACK_FAILED,
                originalMessage + " Rollback failed (workflow restored=" + workflowRestored
                        + ", delivery marker restored=" + profileRestored + ").");
    }

    private static String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) return exception.getClass().getSimpleName();
        return message.replace('\r', ' ').replace('\n', ' ').substring(
                0, Math.min(message.length(), 160));
    }
}
