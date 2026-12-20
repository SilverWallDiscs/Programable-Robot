package dev.silverwall.programmablerobot.mcp;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.flow.compiler.FlowCompilationResult;
import dev.silverwall.programmablerobot.flow.serialization.FlowSerializer;
import dev.silverwall.programmablerobot.flow.runtime.FlowExecutionService;
import dev.silverwall.programmablerobot.python.RobotExecutionConfig;
import dev.silverwall.programmablerobot.python.RobotPythonRuntime;
import dev.silverwall.programmablerobot.upgrade.RobotUpgrade;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server-thread-only operations exposed through the authenticated local MCP bridge. */
final class RobotMcpService {
    private static final int MAX_LOG_CHARS = 12_000;
    private static final int MAX_FILE_CHARS = 262_144;
    private static final RobotMcpRunHandleRegistry RUN_HANDLES = new RobotMcpRunHandleRegistry();

    private RobotMcpService() { }

    static Object dispatch(MinecraftServer server, RobotMcpConfig config,
                           RobotMcpPrincipal principal, String tool, JsonObject arguments) {
        if (principal == null || tool == null || arguments == null) {
            throw new SecurityException("MCP principal or tool request is missing.");
        }
        try {
            Object result = switch (tool) {
            case "list_robots" -> {
                requireScope(principal, "robots.list");
                yield listRobots(server, principal);
            }
            case "get_robot_status" -> {
                requireScope(principal, "robots.status");
                yield status(requireRobot(server, principal, uuid(arguments, "robot_id")));
            }
            case "get_robot_inventory" -> {
                requireScope(principal, "robot.inventory");
                yield inventory(requireRobot(server, principal, uuid(arguments, "robot_id")));
            }
            case "get_robot_logs" -> {
                requireScope(principal, "robot.logs");
                yield logs(requireRobot(server, principal, uuid(arguments, "robot_id")),
                        integer(arguments, "lines", 40, 1, 100));
            }
            case "list_program_files" -> {
                requireScope(principal, "program.list");
                yield listProgramFiles(requireRobot(server, principal, uuid(arguments, "robot_id")));
            }
            case "read_program_file" -> {
                requireScope(principal, "program.read");
                yield readProgramFile(requireRobot(server, principal, uuid(arguments, "robot_id")),
                        string(arguments, "path", 512));
            }
            case "validate_workflow" -> {
                requireScope(principal, "flow.validate");
                RobotEntity robot = requireRobot(server, principal, uuid(arguments, "robot_id"));
                yield validateWorkflow(robot, string(arguments, "path", 512));
            }
            case "run_saved_workflow" -> {
                requireScope(principal, "workflow.run");
                if (!config.allowWorkflowRuns()) throw new SecurityException("Workflow execution is disabled by server policy.");
                if (!bool(arguments, "confirm")) throw new SecurityException("Set confirm=true after explicit operator approval.");
                String reason = string(arguments, "reason", 240).strip();
                if (reason.length() < 8) throw new IllegalArgumentException("A reason of at least eight characters is required.");
                RobotEntity robot = requireRobot(server, principal, uuid(arguments, "robot_id"));
                yield runWorkflow(robot, principal, string(arguments, "path", 512), reason);
            }
            case "get_workflow_status" -> {
                requireScope(principal, "workflow.status");
                yield workflowStatus(server, principal, uuid(arguments, "robot_id"),
                        uuid(arguments, "run_handle"));
            }
            case "stop_workflow" -> {
                requireScope(principal, "workflow.stop");
                if (!config.allowWorkflowStops()) throw new SecurityException("Workflow stopping is disabled by server policy.");
                if (!bool(arguments, "confirm")) throw new SecurityException("Set confirm=true after explicit operator approval.");
                String reason = string(arguments, "reason", 240).strip();
                if (reason.length() < 8) throw new IllegalArgumentException("A reason of at least eight characters is required.");
                UUID robotId = uuid(arguments, "robot_id");
                UUID handleId = uuid(arguments, "run_handle");
                RobotMcpRunHandleRegistry.Handle handle = RUN_HANDLES.find(handleId, principal.runOwnerId(),
                        System.currentTimeMillis());
                if (handle == null || !handle.robotId().equals(robotId)) {
                    throw new SecurityException("Run handle is not owned by this MCP credential.");
                }
                RobotEntity robot = requireRobot(server, principal, robotId);
                boolean stopped = RobotPythonRuntime.stopIfOwnedBy(robot, principal.runOwnerId());
                robot.appendLog("[MCP] stop_workflow principal=" + principal.id()
                        + " handle=" + handleId + " accepted=" + stopped + " reason=" + safeAuditReason(reason));
                yield Map.of("robot_id", robot.getUUID().toString(), "run_handle", handleId.toString(),
                        "stopped", stopped, "message", stopped ? "Your MCP-launched workflow was stopped." :
                                "That workflow is no longer running.");
            }
                default -> throw new IllegalArgumentException("Unknown RobOS MCP tool.");
            };
            ProgrammableRobot.LOGGER.info("[RobOS MCP] principal={} tool={} outcome=success", principal.id(), tool);
            return result;
        } catch (RuntimeException exception) {
            ProgrammableRobot.LOGGER.warn("[RobOS MCP] principal={} tool={} outcome=denied_or_failed reason={}",
                    principal.id(), tool, safe(exception.getMessage(), 240));
            throw exception;
        }
    }

    private static List<Map<String, Object>> listRobots(MinecraftServer server, RobotMcpPrincipal principal) {
        List<RobotEntity> robots = accessibleRobots(server, principal);
        robots.sort(Comparator.comparing(RobotEntity::getRobotName, String.CASE_INSENSITIVE_ORDER));
        List<Map<String, Object>> result = new ArrayList<>();
        for (RobotEntity robot : robots) result.add(status(robot));
        return List.copyOf(result);
    }

    private static Map<String, Object> status(RobotEntity robot) {
        ServerLevel level = (ServerLevel) robot.level();
        int battery = Math.round(100.0F * robot.getBatteryLevel() / Math.max(1, robot.getBatteryCapacity()));
        Set<String> upgrades = java.util.Arrays.stream(RobotUpgrade.values())
                .filter(robot::hasUpgrade).map(RobotUpgrade::id).collect(java.util.stream.Collectors.toSet());
        RobotPythonRuntime.ProcessSnapshot process = RobotPythonRuntime.processSnapshot(robot);
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("robot_id", robot.getUUID().toString());
        value.put("name", robot.getRobotName());
        value.put("dimension", level.dimension().identifier().toString());
        value.put("x", robot.blockPosition().getX());
        value.put("y", robot.blockPosition().getY());
        value.put("z", robot.blockPosition().getZ());
        value.put("battery_percent", battery);
        value.put("running", robot.isRunning());
        value.put("runtime_state", safe(robot.getRuntimeMessage(), 200));
        value.put("program_state", process.state());
        value.put("program_file", process.programFile());
        value.put("elapsed_millis", process.elapsedMillis());
        value.put("queue_position", process.queuePosition());
        value.put("current_node", process.activeNodeId());
        value.put("manual_control", robot.isRemoteControlled());
        value.put("action_in_progress", robot.isPerformingAction());
        value.put("upgrades", upgrades.stream().sorted().toList());
        value.put("last_automation_event", robot.getAutomationLastEvent());
        value.put("last_automation_outcome", robot.getAutomationLastOutcome());
        return value;
    }

    private static Map<String, Object> inventory(RobotEntity robot) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (int slot = 0; slot < robot.getRobotInventory().size(); slot++) {
            ItemStack stack = robot.getRobotInventory().get(slot);
            if (!stack.isEmpty()) {
                items.add(Map.of("slot", slot, "item_id",
                        BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), "count", stack.getCount()));
            }
        }
        ItemStack hand = robot.getRobotHand();
        Map<String, Object> held = hand.isEmpty() ? Map.of()
                : Map.of("item_id", BuiltInRegistries.ITEM.getKey(hand.getItem()).toString(), "count", hand.getCount());
        return Map.of("robot_id", robot.getUUID().toString(), "items", items, "hand", held);
    }

    private static Map<String, Object> logs(RobotEntity robot, int lines) {
        String[] all = robot.getLogs().split("\\R", -1);
        int first = Math.max(0, all.length - lines);
        StringBuilder result = new StringBuilder();
        for (int i = first; i < all.length; i++) {
            if (result.length() > 0) result.append('\n');
            result.append(all[i]);
        }
        String content = result.length() > MAX_LOG_CHARS
                ? result.substring(result.length() - MAX_LOG_CHARS) : result.toString();
        return Map.of("robot_id", robot.getUUID().toString(), "lines", Math.min(lines, all.length), "content", content);
    }

    private static List<Map<String, Object>> listProgramFiles(RobotEntity robot) {
        List<Map<String, Object>> result = new ArrayList<>();
        robot.getProgramFiles().entrySet().stream()
                .filter(entry -> permittedProgramPath(entry.getKey()))
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> result.add(Map.of("path", entry.getKey(), "characters", entry.getValue().length())));
        return List.copyOf(result);
    }

    private static Map<String, Object> readProgramFile(RobotEntity robot, String path) {
        if (!permittedProgramPath(path) || path.equals("logs/latest.log")) {
            throw new SecurityException("That file path is not exposed through the MCP read API.");
        }
        String source = robot.getProgramFile(path);
        if (source == null) throw new IllegalArgumentException("Program file was not found.");
        if (source.length() > MAX_FILE_CHARS) {
            throw new IllegalArgumentException("File exceeds the MCP read limit; validate it or use the in-game editor.");
        }
        return Map.of("robot_id", robot.getUUID().toString(), "path", path, "content", source);
    }

    private static Map<String, Object> validateWorkflow(RobotEntity robot, String path) {
        CompiledWorkflow compiled = compile(robot, path);
        return Map.of(
                "robot_id", robot.getUUID().toString(),
                "path", path,
                "valid", true,
                "node_count", compiled.workflow.nodes().size(),
                "generated_python_characters", compiled.compilation.source().length(),
                "diagnostics", compiled.compilation.diagnostics().stream()
                        .map(diagnostic -> Map.of("severity", diagnostic.severity().name(),
                                "code", diagnostic.code(), "message", diagnostic.message(),
                                "node_id", diagnostic.nodeId() == null ? "" : diagnostic.nodeId()))
                        .toList()
        );
    }

    private static Map<String, Object> runWorkflow(RobotEntity robot, RobotMcpPrincipal principal,
                                                     String path, String reason) {
        CompiledWorkflow compiled = compile(robot, path);
        boolean started = RobotPythonRuntime.tryStart(robot, compiled.compilation.source(),
                compiled.compilation().lineToNodeId(), path, Set.of(), principal.runOwnerId());
        robot.appendLog("[MCP] run_saved_workflow principal=" + principal.id()
                + " accepted=" + started + " path=" + path + " reason=" + safeAuditReason(reason));
        if (!started) {
            return Map.of("robot_id", robot.getUUID().toString(), "path", path, "started", false,
                    "message", "Workflow could not start; the robot may be busy, under manual control or the runtime queue is full.");
        }
        RobotMcpRunHandleRegistry.Handle handle = RUN_HANDLES.register(robot.getUUID(),
                principal.runOwnerId(), path, System.currentTimeMillis());
        return Map.of("robot_id", robot.getUUID().toString(), "path", path, "started", true,
                "run_handle", handle.id().toString(),
                "status", safe(RobotPythonRuntime.processSnapshot(robot).state(), 100),
                "message", "Workflow was admitted. Poll get_workflow_status with run_handle to inspect progress.");
    }

    private static Map<String, Object> workflowStatus(MinecraftServer server, RobotMcpPrincipal principal,
                                                       UUID robotId, UUID runHandleId) {
        RobotMcpRunHandleRegistry.Handle handle = RUN_HANDLES.find(runHandleId, principal.runOwnerId(),
                System.currentTimeMillis());
        if (handle == null || !handle.robotId().equals(robotId)) {
            throw new IllegalArgumentException("Run handle was not found or does not belong to this MCP credential.");
        }
        RobotEntity robot = requireRobot(server, principal, robotId);
        RobotPythonRuntime.ProcessSnapshot process = RobotPythonRuntime.processSnapshot(robot, principal.runOwnerId());
        boolean ownedRunActive = !process.state().isBlank();
        String status = ownedRunActive ? safe(process.state(), 100) : "NOT_RUNNING";
        return Map.of("run_handle", runHandleId.toString(), "robot_id", robotId.toString(),
                "path", handle.programPath(), "status", status,
                "running", ownedRunActive, "elapsed_millis", process.elapsedMillis(),
                "queue_position", process.queuePosition(), "current_node", safe(process.activeNodeId(), 128));
    }

    private static CompiledWorkflow compile(RobotEntity robot, String rawPath) {
        String path = normalizePath(rawPath);
        if (path == null || !path.endsWith(".rflow")) {
            throw new IllegalArgumentException("Only a saved .rflow workflow can be validated or run.");
        }
        String document = robot.getProgramFile(path);
        if (document == null) throw new IllegalArgumentException("Workflow file was not found.");
        try {
            FlowExecutionService.PreparedFlow prepared = FlowExecutionService.prepare(
                    document, RobotExecutionConfig.flowLimits(), RobotExecutionConfig.flowCompilerOptions(),
                    robot::getProgramFile);
            var workflow = FlowSerializer.deserialize(prepared.storedDocument(), RobotExecutionConfig.flowLimits());
            return new CompiledWorkflow(workflow, prepared.compilation());
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Workflow validation failed: " + safe(exception.getMessage(), 240));
        }
    }

    private record CompiledWorkflow(dev.silverwall.programmablerobot.flow.model.Workflow workflow,
                                    FlowCompilationResult compilation) { }

    private static RobotEntity requireRobot(MinecraftServer server, RobotMcpPrincipal principal, UUID robotId) {
        if (!principal.allowsRobot(robotId)) throw new SecurityException("Robot is not in this credential's allowlist.");
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof RobotEntity robot && robot.getUUID().equals(robotId)
                        && !robot.isRemoved() && robot.isAlive()) {
                    if (!robot.canBeAccessedBy(principal.minecraftPlayerUuid())) {
                        throw new SecurityException("Minecraft Security Lock denied this MCP principal.");
                    }
                    return robot;
                }
            }
        }
        throw new IllegalArgumentException("Robot is not currently loaded on the server.");
    }

    private static List<RobotEntity> accessibleRobots(MinecraftServer server, RobotMcpPrincipal principal) {
        List<RobotEntity> result = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof RobotEntity robot && !robot.isRemoved() && robot.isAlive()
                        && principal.allowsRobot(robot.getUUID())
                        && robot.canBeAccessedBy(principal.minecraftPlayerUuid())) {
                    result.add(robot);
                }
            }
        }
        return result;
    }

    private static void requireScope(RobotMcpPrincipal principal, String scope) {
        if (!principal.hasScope(scope)) throw new SecurityException("MCP credential lacks scope: " + scope);
    }

    private static boolean permittedProgramPath(String path) {
        String normalized = normalizePath(path);
        if (normalized == null || normalized.startsWith("config/") || normalized.startsWith(".")
                || normalized.toLowerCase(java.util.Locale.ROOT).contains("secret")
                || normalized.toLowerCase(java.util.Locale.ROOT).contains("token")
                || normalized.equals("logs/latest.log")) return false;
        return normalized.equals("main.py") || normalized.equals("main.rflow")
                || normalized.endsWith(".py") || normalized.endsWith(".rflow")
                || normalized.equals("info.txt");
    }

    private static String normalizePath(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 512) return null;
        String value = raw.replace('\\', '/');
        if (value.startsWith("/") || value.matches("^[A-Za-z]:.*")) return null;
        String[] parts = value.split("/", -1);
        for (String part : parts) {
            if (part.isBlank() || part.equals(".") || part.equals("..")) return null;
        }
        return value;
    }

    private static UUID uuid(JsonObject arguments, String key) {
        try {
            return UUID.fromString(string(arguments, key, 36));
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("A valid robot_id UUID is required.");
        }
    }

    private static String string(JsonObject arguments, String key, int maximum) {
        if (arguments == null || !arguments.has(key) || !arguments.get(key).isJsonPrimitive()
                || !arguments.getAsJsonPrimitive(key).isString()) {
            throw new IllegalArgumentException("Missing string parameter: " + key);
        }
        String value = arguments.get(key).getAsString();
        if (value.length() > maximum) throw new IllegalArgumentException("Parameter exceeds its size limit: " + key);
        return value;
    }

    private static int integer(JsonObject arguments, String key, int fallback, int minimum, int maximum) {
        if (arguments == null || !arguments.has(key)) return fallback;
        try {
            return Math.max(minimum, Math.min(maximum, arguments.get(key).getAsInt()));
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Parameter must be an integer: " + key);
        }
    }

    private static boolean bool(JsonObject arguments, String key) {
        return arguments != null && arguments.has(key) && arguments.get(key).isJsonPrimitive()
                && arguments.getAsJsonPrimitive(key).isBoolean() && arguments.get(key).getAsBoolean();
    }

    private static String safeAuditReason(String reason) {
        return reason.replace('\r', ' ').replace('\n', ' ').replace('|', '/').strip();
    }

    private static String safe(String value, int maximum) {
        if (value == null) return "";
        String normalized = value.replace('\r', ' ').replace('\n', ' ').strip();
        return normalized.substring(0, Math.min(maximum, normalized.length()));
    }
}
