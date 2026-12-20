package dev.silverwall.programmablerobot.mcp;

import com.google.gson.Gson;
import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.flow.compiler.FlowCompilationException;
import dev.silverwall.programmablerobot.flow.compiler.FlowCompilationResult;
import dev.silverwall.programmablerobot.flow.runtime.FlowExecutionService;
import dev.silverwall.programmablerobot.flow.validation.FlowDiagnostic;
import dev.silverwall.programmablerobot.python.RobotExecutionConfig;
import dev.silverwall.programmablerobot.python.RobotPythonRuntime;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.McpSchema.CallToolOutcome;
import io.modelcontextprotocol.modern.McpSchema.CallToolRequest;
import io.modelcontextprotocol.modern.McpSchema.CallToolResult;
import io.modelcontextprotocol.modern.McpSchema.TextContent;
import io.modelcontextprotocol.modern.McpSchema.Tool;
import io.modelcontextprotocol.modern.server.McpRequestContext;
import io.modelcontextprotocol.modern.server.McpSyncResponse;
import io.modelcontextprotocol.modern.server.feature.McpSyncTool;
import io.modelcontextprotocol.modern.server.feature.McpSyncToolRepository;
import io.modelcontextprotocol.modern.server.feature.ToolsPage;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Read-only RobOS tools. Every lookup of a live RobotEntity is performed through
 * RobosMcpTaskQueue and re-checks both the configured UUID allowlist and Security Lock.
 */
final class RobosMcpToolRepository implements McpSyncToolRepository {
    static final String PRINCIPAL_CONTEXT_KEY =
            "dev.silverwall.programmablerobot.mcp.serverPrincipal";

    private static final int MAX_FILE_READ_BYTES = 65_536;
    private static final int MAX_LOG_LINES = 100;
    private static final int MAX_FILE_ENTRIES = 128;

    private final MinecraftServer server;
    private final RobosMcpConfig config;
    private final RobosMcpTaskQueue taskQueue;
    private final Gson gson = new Gson();
    private final Map<String, McpSyncTool> tools;

    RobosMcpToolRepository(MinecraftServer server, RobosMcpConfig config) {
        this.server = server;
        this.config = config;
        this.taskQueue = new RobosMcpTaskQueue(server, config.requestTimeoutMillis());

        Map<String, McpSyncTool> registered = new LinkedHashMap<>();
        addTool(registered, "list_robots",
                "List loaded robots whose UUIDs are explicitly allowlisted and accessible to the configured server principal.",
                schema(Map.of()), this::listRobots);
        addTool(registered, "get_robot_status",
                "Read a permitted robot's position, dimension, battery and current process state.",
                schema(Map.of("robot_uuid", stringProperty("Robot entity UUID.")), List.of("robot_uuid")),
                this::getRobotStatus);
        addTool(registered, "get_robot_inventory",
                "Read a permitted robot's inventory and installed upgrades. Item NBT is not exposed.",
                schema(Map.of("robot_uuid", stringProperty("Robot entity UUID.")), List.of("robot_uuid")),
                this::getRobotInventory);
        addTool(registered, "get_robot_logs",
                "Read a bounded tail of a permitted robot's recent output and error log.",
                schema(Map.of(
                        "robot_uuid", stringProperty("Robot entity UUID."),
                        "max_lines", integerProperty("Number of trailing lines to return (1..100).")
                ), List.of("robot_uuid")), this::getRobotLogs);
        addTool(registered, "list_robot_files",
                "List files and directories in a permitted robot's virtual workspace. No host filesystem paths are exposed.",
                schema(Map.of("robot_uuid", stringProperty("Robot entity UUID.")), List.of("robot_uuid")),
                this::listRobotFiles);
        addTool(registered, "read_robot_file",
                "Read a permitted file from a robot's virtual workspace, subject to a 64 KiB response limit.",
                schema(Map.of(
                        "robot_uuid", stringProperty("Robot entity UUID."),
                        "path", stringProperty("Relative path inside the robot workspace.")
                ), List.of("robot_uuid", "path")), this::readRobotFile);
        addTool(registered, "validate_workflow",
                "Validate and compile a saved .rflow document using the mod's existing Flow pipeline without saving or executing it.",
                schema(Map.of(
                        "robot_uuid", stringProperty("Robot entity UUID."),
                        "path", stringProperty("Relative path to a saved .rflow file.")
                ), List.of("robot_uuid", "path")), this::validateWorkflow);
        addTool(registered, "get_run_status",
                "Read the current state of a permitted robot's program or RobOS Flow execution.",
                schema(Map.of("robot_uuid", stringProperty("Robot entity UUID.")), List.of("robot_uuid")),
                this::getRunStatus);
        this.tools = Map.copyOf(registered);
    }

    private void addTool(Map<String, McpSyncTool> target, String name, String description,
                         Map<String, Object> inputSchema, McpSyncTool.Handler handler) {
        Tool definition = Tool.builder(name, inputSchema).description(description).build();
        target.put(name, McpSyncTool.of(definition, handler));
    }

    @Override
    public ToolsPage list(McpRequestContext context, String cursor) {
        if (cursor != null && !cursor.isBlank()) return ToolsPage.of(List.of());
        return ToolsPage.of(tools.values().stream().map(McpSyncTool::definition).toList());
    }

    @Override
    public McpSyncTool find(McpRequestContext context, String name) {
        return tools.get(name);
    }

    private McpSyncResponse<CallToolOutcome> listRobots(McpRequestContext context, CallToolRequest request) {
        try {
            ensurePrincipal(context);
            ensureReadPermission();
            List<Map<String, Object>> robots = taskQueue.call(() -> {
                List<Map<String, Object>> result = new ArrayList<>();
                for (UUID uuid : config.allowedRobotUuids().stream().sorted().toList()) {
                    RobotEntity robot = findLoadedRobot(uuid);
                    if (isAccessible(robot, uuid)) result.add(robotSummary(robot));
                }
                return result;
            });
            audit(context, request.name(), "-", "success");
            return success(Map.of("robots", robots, "count", robots.size()));
        } catch (Exception exception) {
            audit(context, request.name(), "-", "denied_or_failed");
            return failure(safeMessage(exception));
        }
    }

    private McpSyncResponse<CallToolOutcome> getRobotStatus(McpRequestContext context, CallToolRequest request) {
        return readRobotTool(context, request, robot -> {
            RobotPythonRuntime.ProcessSnapshot process = RobotPythonRuntime.processSnapshot(robot);
            String processState = process.state().isBlank() ? robot.getRuntimeMessage() : process.state();
            Map<String, Object> position = new LinkedHashMap<>();
            position.put("x", robot.getX());
            position.put("y", robot.getY());
            position.put("z", robot.getZ());

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("robot_uuid", robot.getUUID().toString());
            result.put("name", robot.getRobotName());
            result.put("dimension", robot.level().dimension().identifier().toString());
            result.put("position", position);
            result.put("battery", robot.getBatteryLevel());
            result.put("battery_capacity", robot.getBatteryCapacity());
            result.put("battery_percent", robot.getBatteryCapacity() <= 0 ? 0
                    : Math.round(robot.getBatteryLevel() * 100.0F / robot.getBatteryCapacity()));
            result.put("charging", robot.isCharging());
            result.put("running", robot.isRunning());
            result.put("remote_controlled", robot.isRemoteControlled());
            result.put("process_state", processState);
            result.put("program_file", process.programFile());
            result.put("elapsed_millis", process.elapsedMillis());
            result.put("queue_position", process.queuePosition());
            result.put("active_node_id", process.activeNodeId());
            result.put("runtime_message", robot.getRuntimeMessage());
            return result;
        });
    }

    private McpSyncResponse<CallToolOutcome> getRobotInventory(McpRequestContext context, CallToolRequest request) {
        return readRobotTool(context, request, robot -> {
            List<Map<String, Object>> slots = new ArrayList<>();
            for (int slot = 0; slot < robot.getRobotInventory().size(); slot++) {
                ItemStack stack = robot.getRobotInventory().get(slot);
                if (!stack.isEmpty()) slots.add(itemStack(slot, stack));
            }

            List<Map<String, Object>> upgrades = new ArrayList<>();
            for (int slot = 0; slot < robot.getRobotUpgrades().size(); slot++) {
                ItemStack stack = robot.getRobotUpgrades().get(slot);
                if (!stack.isEmpty()) upgrades.add(itemStack(slot, stack));
            }

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("robot_uuid", robot.getUUID().toString());
            result.put("slots", slots);
            result.put("upgrades", upgrades);
            result.put("hand", robot.getRobotHand().isEmpty()
                    ? Map.of("empty", true) : itemStack(-1, robot.getRobotHand()));
            return result;
        });
    }

    private McpSyncResponse<CallToolOutcome> getRobotLogs(McpRequestContext context, CallToolRequest request) {
        return readRobotTool(context, request, robot -> {
            int maxLines = integerArgument(request, "max_lines", 50);
            maxLines = Math.max(1, Math.min(MAX_LOG_LINES, maxLines));
            String[] lines = robot.getLogs().split("\\R", -1);
            int start = Math.max(0, lines.length - maxLines);
            StringBuilder tail = new StringBuilder();
            for (int index = start; index < lines.length; index++) {
                if (tail.length() > 0) tail.append('\n');
                tail.append(lines[index]);
            }
            String text = tail.toString();
            if (text.length() > 12_000) text = text.substring(text.length() - 12_000);
            return Map.of("robot_uuid", robot.getUUID().toString(),
                    "lines_returned", Math.min(maxLines, lines.length - start), "logs", text);
        });
    }

    private McpSyncResponse<CallToolOutcome> listRobotFiles(McpRequestContext context, CallToolRequest request) {
        return readRobotTool(context, request, robot -> {
            Map<String, String> files = robot.getProgramFiles();
            List<Map<String, Object>> fileEntries = files.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .limit(MAX_FILE_ENTRIES)
                    .map(entry -> {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("path", entry.getKey());
                        item.put("characters", entry.getValue().length());
                        item.put("bytes", entry.getValue().getBytes(StandardCharsets.UTF_8).length);
                        return item;
                    }).toList();
            List<String> directories = robot.getProgramDirectories().stream()
                    .sorted().limit(MAX_FILE_ENTRIES).toList();
            return Map.of("robot_uuid", robot.getUUID().toString(),
                    "files", fileEntries, "directories", directories,
                    "truncated", files.size() > MAX_FILE_ENTRIES
                            || robot.getProgramDirectories().size() > MAX_FILE_ENTRIES);
        });
    }

    private McpSyncResponse<CallToolOutcome> readRobotFile(McpRequestContext context, CallToolRequest request) {
        return readRobotTool(context, request, robot -> {
            String path = stringArgument(request, "path");
            if (!isSafeVirtualPath(path)) throw new IllegalArgumentException("Invalid robot workspace path.");
            String content = robot.getProgramFile(path);
            if (content == null) throw new IllegalArgumentException("File not found in the robot workspace.");
            int bytes = content.getBytes(StandardCharsets.UTF_8).length;
            if (bytes > MAX_FILE_READ_BYTES) {
                throw new IllegalArgumentException("File exceeds the MCP read limit of 65536 bytes.");
            }
            return Map.of("robot_uuid", robot.getUUID().toString(), "path", path,
                    "bytes", bytes, "content", content);
        });
    }

    private McpSyncResponse<CallToolOutcome> validateWorkflow(McpRequestContext context, CallToolRequest request) {
        try {
            ensurePrincipal(context);
            ensureReadPermission();
            UUID robotUuid = uuidArgument(request);
            String path = stringArgument(request, "path");
            if (!path.endsWith(".rflow") || !isSafeVirtualPath(path)) {
                throw new IllegalArgumentException("Only a saved .rflow file in the robot workspace can be validated.");
            }

            WorkflowInput input = taskQueue.call(() -> {
                RobotEntity robot = requireRobot(robotUuid);
                String document = robot.getProgramFile(path);
                if (document == null) throw new IllegalArgumentException("Workflow file not found.");
                return new WorkflowInput(document, Map.copyOf(robot.getProgramFiles()));
            });

            try {
                FlowExecutionService.PreparedFlow prepared = FlowExecutionService.prepare(
                        input.document(), RobotExecutionConfig.flowLimits(),
                        RobotExecutionConfig.flowCompilerOptions(), input.files()::get);
                FlowCompilationResult compilation = prepared.compilation();
                List<Map<String, Object>> diagnostics = compilation.diagnostics().stream()
                        .map(RobosMcpToolRepository::diagnosticMap).toList();
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("robot_uuid", robotUuid.toString());
                result.put("path", path);
                result.put("valid", true);
                result.put("generated_lines", compilation.source().lines().count());
                result.put("diagnostics", diagnostics);
                audit(context, request.name(), robotUuid.toString(), "success");
                return success(result);
            } catch (FlowCompilationException exception) {
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("robot_uuid", robotUuid.toString());
                result.put("path", path);
                result.put("valid", false);
                result.put("diagnostics", exception.diagnostics().stream()
                        .map(RobosMcpToolRepository::diagnosticMap).toList());
                audit(context, request.name(), robotUuid.toString(), "validation_failed");
                return success(result);
            } catch (RuntimeException exception) {
                audit(context, request.name(), robotUuid.toString(), "validation_failed");
                return failure(safeMessage(exception));
            }
        } catch (Exception exception) {
            audit(context, request.name(), "-", "denied_or_failed");
            return failure(safeMessage(exception));
        }
    }

    private McpSyncResponse<CallToolOutcome> getRunStatus(McpRequestContext context, CallToolRequest request) {
        return readRobotTool(context, request, robot -> {
            RobotPythonRuntime.ProcessSnapshot process = RobotPythonRuntime.processSnapshot(robot);
            String state = process.state().isBlank() ? robot.getRuntimeMessage() : process.state();
            return Map.of(
                    "robot_uuid", robot.getUUID().toString(),
                    "running", robot.isRunning(),
                    "state", state == null ? "" : state,
                    "program_file", process.programFile(),
                    "elapsed_millis", process.elapsedMillis(),
                    "queue_position", process.queuePosition(),
                    "active_node_id", process.activeNodeId(),
                    "runtime_message", robot.getRuntimeMessage() == null ? "" : robot.getRuntimeMessage()
            );
        });
    }

    private McpSyncResponse<CallToolOutcome> readRobotTool(
            McpRequestContext context, CallToolRequest request,
            java.util.function.Function<RobotEntity, Map<String, Object>> operation) {
        try {
            ensurePrincipal(context);
            ensureReadPermission();
            UUID robotUuid = uuidArgument(request);
            Map<String, Object> result = taskQueue.call(() -> {
                RobotEntity robot = requireRobot(robotUuid);
                return operation.apply(robot);
            });
            audit(context, request.name(), robotUuid.toString(), "success");
            return success(result);
        } catch (Exception exception) {
            audit(context, request.name(), "-", "denied_or_failed");
            return failure(safeMessage(exception));
        }
    }

    private void ensurePrincipal(McpRequestContext context) {
        Object principal = context.transportContext().get(PRINCIPAL_CONTEXT_KEY);
        if (!config.principalUuid().toString().equals(principal)) {
            throw new SecurityException("MCP request has no authenticated server principal.");
        }
    }

    private void ensureReadPermission() {
        if (!config.readEnabled()) throw new SecurityException("MCP read permission is disabled.");
    }

    private RobotEntity requireRobot(UUID robotUuid) {
        if (!config.allowsRobot(robotUuid)) throw new SecurityException("Robot UUID is not in the MCP allowlist.");
        RobotEntity robot = findLoadedRobot(robotUuid);
        if (robot == null) throw new IllegalArgumentException("Robot is not currently loaded on this server.");
        if (!robot.canBeAccessedBy(config.principalUuid())) {
            throw new SecurityException("The configured MCP principal cannot access this robot (Security Lock).");
        }
        return robot;
    }

    private boolean isAccessible(RobotEntity robot, UUID requestedUuid) {
        return robot != null && !robot.isRemoved() && robot.getUUID().equals(requestedUuid)
                && config.allowsRobot(requestedUuid)
                && robot.canBeAccessedBy(config.principalUuid());
    }

    private RobotEntity findLoadedRobot(UUID uuid) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(uuid) instanceof RobotEntity robot && !robot.isRemoved()) return robot;
        }
        return null;
    }

    private static Map<String, Object> robotSummary(RobotEntity robot) {
        return Map.of(
                "robot_uuid", robot.getUUID().toString(),
                "name", robot.getRobotName(),
                "dimension", robot.level().dimension().identifier().toString(),
                "battery", robot.getBatteryLevel(),
                "battery_capacity", robot.getBatteryCapacity(),
                "charging", robot.isCharging(),
                "running", robot.isRunning(),
                "runtime_message", robot.getRuntimeMessage() == null ? "" : robot.getRuntimeMessage()
        );
    }

    private static Map<String, Object> itemStack(int slot, ItemStack stack) {
        return Map.of(
                "slot", slot,
                "item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                "count", stack.getCount()
        );
    }

    private static boolean isSafeVirtualPath(String path) {
        return path != null && !path.isBlank() && path.length() <= 128
                && !path.startsWith("/") && !path.contains("..")
                && !path.contains("\\") && !path.contains(":")
                && path.matches("[A-Za-z0-9 _./-]+");
    }

    private static UUID uuidArgument(CallToolRequest request) {
        try {
            return UUID.fromString(stringArgument(request, "robot_uuid"));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("robot_uuid must be a valid UUID.");
        }
    }

    private static String stringArgument(CallToolRequest request, String name) {
        Object value = request.arguments() == null ? null : request.arguments().get(name);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException(name + " must be a non-empty string.");
        }
        return text.strip();
    }

    private static int integerArgument(CallToolRequest request, String name, int fallback) {
        Object value = request.arguments() == null ? null : request.arguments().get(name);
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private static Map<String, Object> diagnosticMap(FlowDiagnostic diagnostic) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("severity", diagnostic.severity().name().toLowerCase());
        result.put("code", diagnostic.code());
        result.put("message", diagnostic.message());
        if (diagnostic.nodeId() != null) result.put("node_id", diagnostic.nodeId());
        if (diagnostic.portId() != null) result.put("port_id", diagnostic.portId());
        return result;
    }

    private static Map<String, Object> schema(Map<String, Object> properties) {
        return schema(properties, List.of());
    }

    private static Map<String, Object> schema(Map<String, Object> properties, List<String> required) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", "object");
        result.put("properties", properties);
        if (!required.isEmpty()) result.put("required", required);
        result.put("additionalProperties", false);
        return result;
    }

    private static Map<String, Object> stringProperty(String description) {
        return Map.of("type", "string", "description", description, "minLength", 1, "maxLength", 128);
    }

    private static Map<String, Object> integerProperty(String description) {
        return Map.of("type", "integer", "description", description, "minimum", 1, "maximum", MAX_LOG_LINES);
    }

    private McpSyncResponse<CallToolOutcome> success(Map<String, Object> result) {
        return McpSyncResponse.result(CallToolResult.builder()
                .addContent(TextContent.builder(gson.toJson(result)).build())
                .structuredContent(result)
                .build());
    }

    private McpSyncResponse<CallToolOutcome> failure(String message) {
        Map<String, Object> result = Map.of("error", message);
        return McpSyncResponse.result(CallToolResult.builder()
                .addContent(TextContent.builder(gson.toJson(result)).build())
                .structuredContent(result)
                .isError(true)
                .build());
    }

    private static String safeMessage(Throwable exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) message = "MCP request could not be completed.";
        message = message.replace('\r', ' ').replace('\n', ' ');
        return message.substring(0, Math.min(message.length(), 240));
    }

    private void audit(McpRequestContext context, String tool, String robotUuid, String outcome) {
        ProgrammableRobot.LOGGER.info("[RobOS MCP] principal={} tool={} robot={} outcome={}",
                config.principalUuid(), tool, robotUuid, outcome);
    }

    private record WorkflowInput(String document, Map<String, String> files) {}
}
