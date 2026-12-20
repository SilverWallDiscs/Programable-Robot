package dev.silverwall.programmablerobot.interaction;

/**
 * Shared visibility and range rule for RobOS discovery, file routing and Fleet operations.
 * The server still supplies the authoritative alive/access checks for each robot.
 */
public final class RobotDiscoveryPolicy {
    private static final double NORMAL_RANGE = 3.0D;
    private static final double ANTENNA_RANGE = 35.0D;

    private RobotDiscoveryPolicy() {}

    public static boolean isVisible(boolean alive, boolean accessible, boolean hasAntenna,
                                    double distanceSquared) {
        if (!alive || !accessible || !Double.isFinite(distanceSquared) || distanceSquared < 0.0D) {
            return false;
        }
        double range = hasAntenna ? ANTENNA_RANGE : NORMAL_RANGE;
        return distanceSquared <= range * range;
    }
}
