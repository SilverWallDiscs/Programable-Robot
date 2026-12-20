package dev.silverwall.programmablerobot.flow.runtime;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class FlowDebugProfileTest {
    @Test
    void storesBreakpointsPerWorkflowWithoutChangingWorkflowDocuments() {
        String first = FlowDebugProfile.updateBreakpoints("", "main.rflow", Set.of("node_a", "node_b"));
        String second = FlowDebugProfile.updateBreakpoints(first, "modules/patrol.rflow", Set.of("node_c"));

        assertEquals(Set.of("node_a", "node_b"),
                FlowDebugProfile.breakpointsFor(second, "main.rflow"));
        assertEquals(Set.of("node_c"),
                FlowDebugProfile.breakpointsFor(second, "modules/patrol.rflow"));
        assertTrue(FlowDebugProfile.updateBreakpoints(second, "main.rflow", Set.of())
                .contains("modules/patrol.rflow"));
    }

    @Test
    void boundsAndSanitizesBreakpointLists() {
        assertEquals(Set.of("safe_node"),
                FlowDebugProfile.parseBreakpointList("safe_node\n../unsafe\n\n"));
        assertTrue(FlowDebugProfile.breakpointsFor("{bad json", "main.rflow").isEmpty());
        assertTrue(FlowDebugProfile.breakpointsFor("{}", "../escape.rflow").isEmpty());
    }
}
