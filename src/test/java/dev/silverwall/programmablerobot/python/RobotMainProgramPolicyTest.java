package dev.silverwall.programmablerobot.python;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RobotMainProgramPolicyTest {
    @Test
    void mainFlowTakesPriorityWithoutRemovingThePythonProgram() {
        Map<String, String> files = Map.of(
                "main.py", "print('python remains intact')",
                "main.rflow", "ROBOS_FLOW|2\n");

        assertEquals(RobotMainProgramPolicy.EntryPoint.FLOW, RobotMainProgramPolicy.select(files));
        assertEquals("print('python remains intact')", files.get("main.py"));
    }

    @Test
    void anEmptyMainFlowStillCountsAsConfiguredAndDoesNotSilentlyFallback() {
        assertEquals(RobotMainProgramPolicy.EntryPoint.FLOW,
                RobotMainProgramPolicy.select(Map.of("main.py", "print('legacy')", "main.rflow", "")));
    }

    @Test
    void explicitPythonRunBypassesTheDefaultFlowEntryPoint() {
        assertEquals(RobotMainProgramPolicy.EntryPoint.PYTHON,
                RobotMainProgramPolicy.explicitEntryPoint("@123e4567-e89b-12d3-a456-426614174000/main.py"));
        assertEquals(RobotMainProgramPolicy.EntryPoint.PYTHON,
                RobotMainProgramPolicy.explicitEntryPoint("main.py"));
    }

    @Test
    void explicitFlowRunTargetsOnlyTheRootFlowEntryPoint() {
        assertEquals(RobotMainProgramPolicy.EntryPoint.FLOW,
                RobotMainProgramPolicy.explicitEntryPoint("@123e4567-e89b-12d3-a456-426614174000/main.rflow"));
        assertThrows(IllegalArgumentException.class,
                () -> RobotMainProgramPolicy.explicitEntryPoint("@123e4567-e89b-12d3-a456-426614174000/modules/helper.py"));
        assertThrows(IllegalArgumentException.class,
                () -> RobotMainProgramPolicy.explicitEntryPoint("@123e4567-e89b-12d3-a456-426614174000/"));
    }

    @Test
    void fallsBackToPythonOnlyWhenTheRootMainFlowFileIsAbsent() {
        assertEquals(RobotMainProgramPolicy.EntryPoint.PYTHON,
                RobotMainProgramPolicy.select(Map.of("main.py", "print('legacy')")));
        assertEquals(RobotMainProgramPolicy.EntryPoint.PYTHON,
                RobotMainProgramPolicy.select(Map.of("modules/main.rflow", "not an entry point")));
        assertEquals(RobotMainProgramPolicy.EntryPoint.PYTHON, RobotMainProgramPolicy.select(null));
    }
}
