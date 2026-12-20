package dev.silverwall.programmablerobot.automation;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RobotFleetAssignmentPolicyTest {
    private static final RobotFleetProfile.Role ROLE =
            new RobotFleetProfile.Role("Miner", 50, List.of("scanner", "long_arm"), true);

    @Test
    void offlineAndUnauthorizedRobotsAreRejected() {
        var offline = RobotFleetAssignmentPolicy.evaluate(ROLE,
                new RobotFleetAssignmentPolicy.Candidate(false, false, false, false, false, 100, Set.of()));
        var denied = RobotFleetAssignmentPolicy.evaluate(ROLE,
                new RobotFleetAssignmentPolicy.Candidate(true, false, false, false, false, 100, Set.of()));

        assertEquals(RobotFleetAssignmentPolicy.Rejection.OFFLINE, offline.rejection());
        assertEquals(RobotFleetAssignmentPolicy.Rejection.ACCESS_DENIED, denied.rejection());
    }

    @Test
    void availabilityBatteryAndUpgradeRequirementsAreEnforced() {
        var running = candidate(true, false, false, 100, Set.of("scanner", "long_arm"));
        var remote = candidate(false, true, true, 100, Set.of("scanner", "long_arm"));
        var lowBattery = candidate(false, false, false, 20, Set.of("scanner", "long_arm"));
        var missingUpgrade = candidate(false, false, false, 90, Set.of("scanner"));

        assertEquals(RobotFleetAssignmentPolicy.Rejection.ALREADY_RUNNING,
                RobotFleetAssignmentPolicy.evaluate(ROLE, running).rejection());
        assertEquals(RobotFleetAssignmentPolicy.Rejection.MANUAL_CONTROL,
                RobotFleetAssignmentPolicy.evaluate(ROLE, remote).rejection());
        assertEquals(RobotFleetAssignmentPolicy.Rejection.LOW_BATTERY,
                RobotFleetAssignmentPolicy.evaluate(ROLE, lowBattery).rejection());
        assertEquals(RobotFleetAssignmentPolicy.Rejection.MISSING_UPGRADE,
                RobotFleetAssignmentPolicy.evaluate(ROLE, missingUpgrade).rejection());
    }

    @Test
    void idlePolicyCanRejectOrAllowAnExistingRobotAction() {
        var action = candidate(false, false, true, 100, Set.of("scanner", "long_arm"));
        assertEquals(RobotFleetAssignmentPolicy.Rejection.ACTION_IN_PROGRESS,
                RobotFleetAssignmentPolicy.evaluate(ROLE, action).rejection());

        var permissiveRole = new RobotFleetProfile.Role("Miner", 50,
                List.of("scanner", "long_arm"), false);
        assertTrue(RobotFleetAssignmentPolicy.evaluate(permissiveRole, action).eligible());
    }

    @Test
    void batteryRequirementUsesFloorRatherThanRoundingUp() {
        assertEquals(49, RobotFleetAssignmentPolicy.batteryPercentFloor(496, 1_000));
        assertEquals(49, RobotFleetAssignmentPolicy.batteryPercentFloor(499, 1_000));
        assertEquals(50, RobotFleetAssignmentPolicy.batteryPercentFloor(500, 1_000));
        assertEquals(100, RobotFleetAssignmentPolicy.batteryPercentFloor(1_200, 1_000));
        assertEquals(0, RobotFleetAssignmentPolicy.batteryPercentFloor(-1, 1_000));
        assertEquals(0, RobotFleetAssignmentPolicy.batteryPercentFloor(10, 0));

        RobotFleetProfile.Role fiftyPercent =
                new RobotFleetProfile.Role("Miner", 50, List.of(), true);
        var belowThreshold = candidate(false, false, false,
                RobotFleetAssignmentPolicy.batteryPercentFloor(496, 1_000), Set.of());
        var atThreshold = candidate(false, false, false,
                RobotFleetAssignmentPolicy.batteryPercentFloor(500, 1_000), Set.of());

        assertEquals(RobotFleetAssignmentPolicy.Rejection.LOW_BATTERY,
                RobotFleetAssignmentPolicy.evaluate(fiftyPercent, belowThreshold).rejection());
        assertTrue(RobotFleetAssignmentPolicy.evaluate(fiftyPercent, atThreshold).eligible());
    }

    @Test
    void eligibleCandidatePassesAndBatteryIsClamped() {
        var candidate = new RobotFleetAssignmentPolicy.Candidate(true, true, false,
                false, false, 140, Set.of("scanner", "long_arm"));
        var result = RobotFleetAssignmentPolicy.evaluate(ROLE, candidate);

        assertTrue(result.eligible());
        assertEquals(RobotFleetAssignmentPolicy.Rejection.NONE, result.rejection());
        assertEquals(100, candidate.batteryPercent());
    }

    private static RobotFleetAssignmentPolicy.Candidate candidate(
            boolean running, boolean remote, boolean action, int battery, Set<String> upgrades) {
        return new RobotFleetAssignmentPolicy.Candidate(true, true, running, remote,
                action, battery, upgrades);
    }
}
