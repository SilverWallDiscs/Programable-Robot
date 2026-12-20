package dev.silverwall.programmablerobot.automation;

import java.util.Set;

/** Pure policy evaluation shared by fleet assignment and tests. */
public final class RobotFleetAssignmentPolicy {
    public enum Rejection {
        NONE,
        OFFLINE,
        ACCESS_DENIED,
        MANUAL_CONTROL,
        ALREADY_RUNNING,
        ACTION_IN_PROGRESS,
        LOW_BATTERY,
        MISSING_UPGRADE
    }

    public record Candidate(boolean loaded, boolean accessible, boolean running,
                            boolean remoteControlled, boolean performingAction,
                            int batteryPercent, Set<String> installedUpgrades) {
        public Candidate {
            batteryPercent = Math.max(0, Math.min(100, batteryPercent));
            installedUpgrades = installedUpgrades == null ? Set.of() : Set.copyOf(installedUpgrades);
        }
    }

    public record Evaluation(boolean eligible, Rejection rejection) {}

    private RobotFleetAssignmentPolicy() {}

    /** Floors the charge percentage so a value below a role threshold cannot round up into eligibility. */
    public static int batteryPercentFloor(int batteryLevel, int batteryCapacity) {
        if (batteryCapacity <= 0 || batteryLevel <= 0) return 0;
        return (int) Math.min(100L, (100L * batteryLevel) / batteryCapacity);
    }

    public static Evaluation evaluate(RobotFleetProfile.Role role, Candidate candidate) {
        if (role == null || candidate == null) {
            throw new IllegalArgumentException("A fleet role and candidate are required.");
        }
        if (!candidate.loaded()) return rejected(Rejection.OFFLINE);
        if (!candidate.accessible()) return rejected(Rejection.ACCESS_DENIED);
        if (candidate.remoteControlled()) return rejected(Rejection.MANUAL_CONTROL);
        if (candidate.running()) return rejected(Rejection.ALREADY_RUNNING);
        if (role.requireIdle() && candidate.performingAction()) return rejected(Rejection.ACTION_IN_PROGRESS);
        if (candidate.batteryPercent() < role.minimumBatteryPercent()) return rejected(Rejection.LOW_BATTERY);
        if (!candidate.installedUpgrades().containsAll(role.requiredUpgrades())) {
            return rejected(Rejection.MISSING_UPGRADE);
        }
        return new Evaluation(true, Rejection.NONE);
    }

    private static Evaluation rejected(Rejection rejection) {
        return new Evaluation(false, rejection);
    }
}
