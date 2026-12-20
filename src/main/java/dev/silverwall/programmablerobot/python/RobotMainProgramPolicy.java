package dev.silverwall.programmablerobot.python;

import java.util.Map;

/**
 * Defines the robot's default program entry point without merging or rewriting source files.
 * The presence of root-level main.rflow selects Flow; otherwise main.py remains the legacy entry point.
 */
public final class RobotMainProgramPolicy {
    public static final String MAIN_FLOW = "main.rflow";
    public static final String MAIN_PYTHON = "main.py";

    public enum EntryPoint { FLOW, PYTHON }

    private RobotMainProgramPolicy() {}

    public static EntryPoint select(Map<String, String> programFiles) {
        return programFiles != null && programFiles.containsKey(MAIN_FLOW)
                ? EntryPoint.FLOW : EntryPoint.PYTHON;
    }
}
