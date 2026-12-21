package dev.silverwall.programmablerobot.automation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Runs a Fleet assignment across a saved group without allowing one target's
 * failure to abort delivery to later robots.
 *
 * Target resolution is deliberately performed after the delivery-history check:
 * a previously delivered robot remains a duplicate even while it is offline.
 */
public final class RobotFleetBatchAssignmentService {
    public enum Status {
        STARTED,
        DUPLICATE,
        SKIPPED,
        FAILED,
        ROLLBACK_FAILED
    }

    public record Outcome<T>(UUID robotId, T target, Status status, String message,
                             RobotFleetAssignmentService.Result assignment) {}

    public record Summary<T>(int started, int skipped, int duplicates, int failed,
                             List<Outcome<T>> outcomes) {
        public Summary {
            outcomes = List.copyOf(outcomes);
        }
    }

    @FunctionalInterface
    public interface DeliveryHistory {
        boolean wasDelivered(UUID robotId);
    }

    @FunctionalInterface
    public interface TargetResolver<T> {
        T resolve(UUID robotId);
    }

    @FunctionalInterface
    public interface TargetAssigner<T> {
        RobotFleetAssignmentService.Result assign(UUID robotId, T target);
    }

    private RobotFleetBatchAssignmentService() {}

    public static <T> Summary<T> execute(List<String> robotIds,
                                         DeliveryHistory history,
                                         TargetResolver<T> resolver,
                                         TargetAssigner<T> assigner) {
        if (robotIds == null || history == null || resolver == null || assigner == null) {
            throw new IllegalArgumentException("Fleet batch assignment is missing required data.");
        }

        int started = 0;
        int skipped = 0;
        int duplicates = 0;
        int failed = 0;
        List<Outcome<T>> outcomes = new ArrayList<>(robotIds.size());

        for (String rawId : robotIds) {
            final UUID robotId;
            try {
                if (rawId == null || rawId.isBlank()) {
                    throw new IllegalArgumentException("Robot id is blank.");
                }
                robotId = UUID.fromString(rawId);
            } catch (IllegalArgumentException exception) {
                skipped++;
                outcomes.add(new Outcome<>(null, null, Status.SKIPPED,
                        "Skipped: invalid robot id.", null));
                continue;
            }

            final boolean duplicate;
            try {
                duplicate = history.wasDelivered(robotId);
            } catch (RuntimeException exception) {
                failed++;
                outcomes.add(failed(robotId, null,
                        "Could not read Fleet delivery history: " + safeMessage(exception)));
                continue;
            }
            if (duplicate) {
                duplicates++;
                outcomes.add(new Outcome<>(robotId, null, Status.DUPLICATE,
                        "Duplicate assignment request ignored; this robot already received the task.", null));
                continue;
            }

            final T target;
            try {
                target = resolver.resolve(robotId);
            } catch (RuntimeException exception) {
                failed++;
                outcomes.add(failed(robotId, null,
                        "Could not resolve Fleet target: " + safeMessage(exception)));
                continue;
            }
            if (target == null) {
                skipped++;
                outcomes.add(new Outcome<>(robotId, null, Status.SKIPPED,
                        "Skipped: robot is offline, out of range, or not accessible.", null));
                continue;
            }

            final RobotFleetAssignmentService.Result assignment;
            try {
                assignment = assigner.assign(robotId, target);
            } catch (RuntimeException exception) {
                failed++;
                outcomes.add(failed(robotId, target,
                        "Assignment failed: " + safeMessage(exception)));
                continue;
            }
            if (assignment == null) {
                failed++;
                outcomes.add(failed(robotId, target, "Assignment failed: target adapter returned no result."));
                continue;
            }

            Status status = mapStatus(assignment.status());
            switch (status) {
                case STARTED -> started++;
                case DUPLICATE -> duplicates++;
                case SKIPPED -> skipped++;
                case FAILED, ROLLBACK_FAILED -> failed++;
            }
            outcomes.add(new Outcome<>(robotId, target, status,
                    safeText(assignment.message()), assignment));
        }

        return new Summary<>(started, skipped, duplicates, failed, outcomes);
    }

    private static <T> Outcome<T> failed(UUID robotId, T target, String message) {
        String safe = safeText(message);
        return new Outcome<>(robotId, target, Status.FAILED, safe,
                new RobotFleetAssignmentService.Result(
                        RobotFleetAssignmentService.Status.FAILED, safe));
    }

    private static Status mapStatus(RobotFleetAssignmentService.Status status) {
        if (status == null) return Status.FAILED;
        return switch (status) {
            case STARTED -> Status.STARTED;
            case DUPLICATE -> Status.DUPLICATE;
            case SKIPPED -> Status.SKIPPED;
            case FAILED -> Status.FAILED;
            case ROLLBACK_FAILED -> Status.ROLLBACK_FAILED;
        };
    }

    private static String safeMessage(RuntimeException exception) {
        if (exception == null) return "unknown error";
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName() : safeText(message);
    }

    private static String safeText(String value) {
        if (value == null || value.isBlank()) return "Fleet assignment failed.";
        String safe = value.replace('\r', ' ').replace('\n', ' ').replace('|', '/').strip();
        return safe.substring(0, Math.min(220, safe.length()));
    }
}
