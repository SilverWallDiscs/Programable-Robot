package dev.silverwall.programmablerobot.flow.runtime;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FlowDiagnosticAdvisorTest {
    @Test
    void suggestsHowToFixLoopBudgetErrors() {
        assertTrue(FlowDiagnosticAdvisor.suggestion("RobOS Flow stopped: loop iteration budget exceeded")
                .contains("Repeat"));
    }

    @Test
    void suggestsMissingUpgradesForApiErrors() {
        assertTrue(FlowDiagnosticAdvisor.suggestion("Scanner upgrade required")
                .contains("upgrade slots"));
    }

    @Test
    void alwaysProvidesAFallbackSuggestion() {
        assertFalse(FlowDiagnosticAdvisor.suggestion("Unexpected runtime failure").isBlank());
    }
}
