package dev.silverwall.programmablerobot.flow.runtime;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FlowTraceTrackerTest {
    @Test
    void mapsTraceLinesToNodeTransitionsAndIgnoresRepeatedLinesInOneNode() {
        FlowTraceTracker tracker = new FlowTraceTracker(Map.of(
                1, "start",
                4, "move",
                9, "wait"
        ));

        assertEquals(new FlowTraceTracker.Transition("", "start", 1),
                tracker.onLine(1).orElseThrow());
        assertTrue(tracker.onLine(2).isEmpty());
        assertEquals(new FlowTraceTracker.Transition("start", "move", 5),
                tracker.onLine(5).orElseThrow());
        assertEquals(new FlowTraceTracker.Transition("move", "wait", 9),
                tracker.onLine(9).orElseThrow());
    }

    @Test
    void mapsRuntimeFailureBackToTheFailingNode() {
        FlowTraceTracker tracker = new FlowTraceTracker(Map.of(1, "start", 5, "inspect"));
        tracker.onLine(5);

        assertEquals(new FlowTraceTracker.Transition("inspect", "inspect", 6),
                tracker.onFailure(6));
    }

    @Test
    void failureBeforeAnyMappedLineUsesTheLastKnownNode() {
        FlowTraceTracker tracker = new FlowTraceTracker(Map.of(3, "move"));
        assertEquals(new FlowTraceTracker.Transition("", "", 1), tracker.onFailure(1));
    }
}
