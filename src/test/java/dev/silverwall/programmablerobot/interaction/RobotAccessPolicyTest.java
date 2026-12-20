package dev.silverwall.programmablerobot.interaction;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RobotAccessPolicyTest {
    @Test
    void unlockedRobotsAreAccessibleWithoutAnOwner() {
        assertTrue(RobotAccessPolicy.canAccess(false, null, null));
        assertTrue(RobotAccessPolicy.canAccess(false, UUID.randomUUID(), UUID.randomUUID()));
    }

    @Test
    void anUnclaimedSecurityLockDoesNotHideTheRobot() {
        assertTrue(RobotAccessPolicy.canAccess(true, null, UUID.randomUUID()));
    }

    @Test
    void aClaimedSecurityLockOnlyAllowsItsOwner() {
        UUID owner = UUID.randomUUID();
        assertTrue(RobotAccessPolicy.canAccess(true, owner, owner));
        assertFalse(RobotAccessPolicy.canAccess(true, owner, UUID.randomUUID()));
        assertFalse(RobotAccessPolicy.canAccess(true, owner, null));
    }
}
