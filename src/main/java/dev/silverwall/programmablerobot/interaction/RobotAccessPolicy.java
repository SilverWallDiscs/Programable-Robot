package dev.silverwall.programmablerobot.interaction;

import java.util.UUID;

/** Pure ownership rule for robots protected by the Security Lock upgrade. */
public final class RobotAccessPolicy {
    private RobotAccessPolicy() {}

    public static boolean canAccess(boolean securityLockInstalled, UUID ownerId, UUID playerId) {
        return !securityLockInstalled || ownerId == null
                || (playerId != null && playerId.equals(ownerId));
    }
}
