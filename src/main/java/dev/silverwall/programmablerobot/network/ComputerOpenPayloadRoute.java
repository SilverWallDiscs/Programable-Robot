package dev.silverwall.programmablerobot.network;

/**
 * Pure routing policy for the clientbound computer_open receiver.
 *
 * Keeping these decisions outside the screen callback makes first-open,
 * same-computer updates and stale-file handling testable without a live client.
 */
public final class ComputerOpenPayloadRoute {
    public enum Destination {
        UPDATE_ROBOS,
        UPDATE_COMPUTER,
        OPEN_ROBOS,
        IGNORE
    }

    private ComputerOpenPayloadRoute() {}

    public static Destination resolve(boolean robosScreenBelongsToComputer,
                                      boolean computerScreenBelongsToComputer,
                                      boolean computerScreenMatchesFile) {
        if (robosScreenBelongsToComputer) return Destination.UPDATE_ROBOS;
        if (!computerScreenBelongsToComputer) return Destination.OPEN_ROBOS;
        return computerScreenMatchesFile ? Destination.UPDATE_COMPUTER : Destination.IGNORE;
    }
}
