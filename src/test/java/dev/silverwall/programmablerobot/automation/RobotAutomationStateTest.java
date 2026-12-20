package dev.silverwall.programmablerobot.automation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RobotAutomationStateTest {
    @Test
    void pendingEventsAreDeduplicatedAndBounded() {
        RobotAutomationState state = new RobotAutomationState();
        assertTrue(state.enqueue("startup"));
        assertFalse(state.enqueue("startup"));
        assertTrue(state.enqueue("interval"));
        assertTrue(state.enqueue("battery_low"));
        assertTrue(state.enqueue("charging_start"));
        assertFalse(state.enqueue("redstone_rising"));
        assertTrue(state.isQueueFull());

        assertEquals("startup", state.pollEvent());
        assertTrue(state.enqueue("redstone_rising"));
        assertEquals("interval", state.pollEvent());
    }

    @Test
    void restoredStateIsSanitized() {
        RobotAutomationState state = new RobotAutomationState();
        state.pendingEvents = null;
        state.lastEvent = "unsafe|event\nname";
        state.lastOutcome = "x".repeat(200);
        state.runsInQuotaWindow = 999;
        state.repair();

        assertNotNull(state.pendingEvents);
        assertTrue(state.pendingEvents.isEmpty());
        assertFalse(state.lastEvent.contains("|"));
        assertFalse(state.lastEvent.contains("\n"));
        assertEquals(120, state.lastOutcome.length());
        assertEquals(60, state.runsInQuotaWindow);
    }
}
