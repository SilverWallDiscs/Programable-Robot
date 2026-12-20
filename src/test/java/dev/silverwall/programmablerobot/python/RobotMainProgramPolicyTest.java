package dev.silverwall.programmablerobot.python;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
    void fallsBackToPythonOnlyWhenTheRootMainFlowFileIsAbsent() {
        assertEquals(RobotMainProgramPolicy.EntryPoint.PYTHON,
                RobotMainProgramPolicy.select(Map.of("main.py", "print('legacy')")));
        assertEquals(RobotMainProgramPolicy.EntryPoint.PYTHON,
                RobotMainProgramPolicy.select(Map.of("modules/main.rflow", "not an entry point")));
        assertEquals(RobotMainProgramPolicy.EntryPoint.PYTHON, RobotMainProgramPolicy.select(null));
    }
}
