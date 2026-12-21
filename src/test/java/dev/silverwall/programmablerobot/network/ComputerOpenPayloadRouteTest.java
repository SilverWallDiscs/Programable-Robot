package dev.silverwall.programmablerobot.network;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class ComputerOpenPayloadRouteTest {
    @Test
    void opensRobosWhenNoMatchingComputerWindowIsActive() {
        assertEquals(ComputerOpenPayloadRoute.Destination.OPEN_ROBOS,
                ComputerOpenPayloadRoute.resolve(false, false, false));
    }

    @Test
    void opensRobosWhenAnotherComputerWindowIsActive() {
        assertEquals(ComputerOpenPayloadRoute.Destination.OPEN_ROBOS,
                ComputerOpenPayloadRoute.resolve(false, false, true));
    }

    @Test
    void updatesTheExistingRobosWindowBeforeConsideringLegacyComputerScreens() {
        assertEquals(ComputerOpenPayloadRoute.Destination.UPDATE_ROBOS,
                ComputerOpenPayloadRoute.resolve(true, true, true));
    }

    @Test
    void updatesTheLegacyComputerWindowOnlyWhenItsFileMatches() {
        assertEquals(ComputerOpenPayloadRoute.Destination.UPDATE_COMPUTER,
                ComputerOpenPayloadRoute.resolve(false, true, true));
    }

    @Test
    void ignoresAnUnrelatedFileForTheActiveComputerWindow() {
        assertEquals(ComputerOpenPayloadRoute.Destination.IGNORE,
                ComputerOpenPayloadRoute.resolve(false, true, false));
    }
}
