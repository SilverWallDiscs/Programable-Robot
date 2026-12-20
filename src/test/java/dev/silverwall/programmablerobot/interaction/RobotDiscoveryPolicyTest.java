package dev.silverwall.programmablerobot.interaction;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RobotDiscoveryPolicyTest {
    @Test
    void normalRobotUsesThreeBlockRangeIncludingTheBoundary() {
        assertTrue(RobotDiscoveryPolicy.isVisible(true, true, false, 9.0D));
        assertFalse(RobotDiscoveryPolicy.isVisible(true, true, false, 9.0001D));
    }

    @Test
    void antennaRobotUsesThirtyFiveBlockRangeIncludingTheBoundary() {
        assertTrue(RobotDiscoveryPolicy.isVisible(true, true, true, 35.0D * 35.0D));
        assertFalse(RobotDiscoveryPolicy.isVisible(true, true, true, 35.0001D * 35.0001D));
    }

    @Test
    void deadOrUnauthorizedRobotsAreNeverVisible() {
        assertFalse(RobotDiscoveryPolicy.isVisible(false, true, true, 1.0D));
        assertFalse(RobotDiscoveryPolicy.isVisible(true, false, true, 1.0D));
    }

    @Test
    void invalidDistancesAreRejected() {
        assertFalse(RobotDiscoveryPolicy.isVisible(true, true, false, Double.NaN));
        assertFalse(RobotDiscoveryPolicy.isVisible(true, true, false, Double.POSITIVE_INFINITY));
        assertFalse(RobotDiscoveryPolicy.isVisible(true, true, false, -1.0D));
    }
}
