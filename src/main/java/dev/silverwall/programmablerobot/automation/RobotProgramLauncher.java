package dev.silverwall.programmablerobot.automation;

import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.flow.runtime.FlowExecutionService;
import dev.silverwall.programmablerobot.flow.runtime.FlowDebugProfile;
import dev.silverwall.programmablerobot.python.RobotExecutionConfig;
import dev.silverwall.programmablerobot.python.RobotMainProgramPolicy;
import dev.silverwall.programmablerobot.python.RobotPythonRuntime;
import net.minecraft.server.level.ServerLevel;

/** Launches the saved main entry point for a server-side automation event. */
public final class RobotProgramLauncher {
    private RobotProgramLauncher() {}

    public static boolean launchMain(RobotEntity robot, String event) {
        if (robot == null || !(robot.level() instanceof ServerLevel) || !robot.isAlive()
                || robot.isRunning() || robot.isRemoteControlled()) {
            return false;
        }

        String safeEvent = safe(event);
        RobotMainProgramPolicy.EntryPoint entryPoint =
                RobotMainProgramPolicy.select(robot.getProgramFiles());

        boolean started;
        if (entryPoint == RobotMainProgramPolicy.EntryPoint.FLOW) {
            String document = robot.getProgramFile(RobotMainProgramPolicy.MAIN_FLOW);
            try {
                FlowExecutionService.PreparedFlow prepared = FlowExecutionService.prepare(
                        document, RobotExecutionConfig.flowLimits(), RobotExecutionConfig.flowCompilerOptions(),
                        robot::getProgramFile);
                if (!robot.saveProgramFile(RobotMainProgramPolicy.MAIN_FLOW, prepared.storedDocument())) {
                    robot.appendLog("[AUTOMATION] Could not persist the validated main.rflow document.");
                    robot.setRuntimeMessage("AUTOMATION ERROR: main.rflow could not be saved");
                    return false;
                }
                java.util.Set<String> breakpoints = FlowDebugProfile.breakpointsFor(
                        robot.getProgramFile(FlowDebugProfile.FILE_PATH), RobotMainProgramPolicy.MAIN_FLOW);
                started = RobotPythonRuntime.tryStart(robot, prepared.compilation().source(),
                        prepared.compilation().lineToNodeId(), RobotMainProgramPolicy.MAIN_FLOW,
                        breakpoints, null);
            } catch (RuntimeException exception) {
                String message = safe(exception.getMessage());
                if (message.isBlank()) message = "Workflow rejected by the server.";
                robot.appendLog("[AUTOMATION] main.rflow rejected for event '" + safeEvent + "': " + message);
                robot.setRuntimeMessage("FLOW REJECTED: " + message.substring(0, Math.min(180, message.length())));
                return false;
            }
        } else {
            started = RobotPythonRuntime.tryStart(robot);
        }

        if (!started) {
            robot.appendLog("[AUTOMATION] Main program did not acquire the robot for event '" + safeEvent + "'.");
            return false;
        }

        robot.appendLog("[AUTOMATION] Started "
                + (entryPoint == RobotMainProgramPolicy.EntryPoint.FLOW ? "main.rflow" : "main.py")
                + " for event '" + safeEvent + "'.");
        return true;
    }

    private static String safe(String value) {
        if (value == null) return "";
        String safe = value.replace('\r', ' ').replace('\n', ' ').replace('|', '/').strip();
        return safe.substring(0, Math.min(180, safe.length()));
    }
}
