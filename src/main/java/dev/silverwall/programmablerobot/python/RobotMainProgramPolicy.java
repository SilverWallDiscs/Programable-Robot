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

    /** Resolves an explicitly selected executable entry point, bypassing the default-entry policy. */
    public static EntryPoint explicitEntryPoint(String virtualPath) {
        if (virtualPath == null || virtualPath.isBlank()) {
            throw new IllegalArgumentException("A program file must be selected.");
        }

        String relativePath = virtualPath;
        if (relativePath.startsWith("@")) {
            int separator = relativePath.indexOf('/');
            if (separator < 2 || separator == relativePath.length() - 1) {
                throw new IllegalArgumentException("Invalid robot program path.");
            }
            relativePath = relativePath.substring(separator + 1);
        }

        return switch (relativePath) {
            case MAIN_PYTHON -> EntryPoint.PYTHON;
            case MAIN_FLOW -> EntryPoint.FLOW;
            default -> throw new IllegalArgumentException(
                    "Only root-level main.py and main.rflow are executable entry points.");
        };
    }

    public static EntryPoint select(Map<String, String> programFiles) {
        return programFiles != null && programFiles.containsKey(MAIN_FLOW)
                ? EntryPoint.FLOW : EntryPoint.PYTHON;
    }
}
