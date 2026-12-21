package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.block.ComputerBlockEntity;
import dev.silverwall.programmablerobot.automation.RobotFleetProfile;
import dev.silverwall.programmablerobot.automation.RobotFleetAssignmentPolicy;
import dev.silverwall.programmablerobot.automation.RobotFleetAssignmentService;
import dev.silverwall.programmablerobot.automation.RobotFleetCoordinator;
import dev.silverwall.programmablerobot.automation.RobotFleetLeaseRegistry;
import dev.silverwall.programmablerobot.upgrade.RobotUpgrade;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.flow.compiler.FlowCompilationException;
import dev.silverwall.programmablerobot.flow.validation.FlowDiagnostic;
import dev.silverwall.programmablerobot.flow.runtime.FlowExecutionService;
import dev.silverwall.programmablerobot.flow.runtime.FlowDebugProfile;
import dev.silverwall.programmablerobot.flow.runtime.FlowDiagnosticAdvisor;
import dev.silverwall.programmablerobot.python.RobotPythonRuntime;
import dev.silverwall.programmablerobot.python.RobotMainProgramPolicy;
import dev.silverwall.programmablerobot.python.RobotExecutionConfig;
import dev.silverwall.programmablerobot.registry.ModBlocks;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class RobotNetworking {
    private static final Gson TASK_MANAGER_GSON = new Gson();
    private static final Map<String, String> TASK_MANAGER_CACHE =
            Collections.synchronizedMap(new LinkedHashMap<>(64, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > 256;
                }
            });

    private RobotNetworking() {}

    public static void clearTaskManagerCache(UUID playerId) {
        if (playerId == null) return;
        synchronized (TASK_MANAGER_CACHE) {
            TASK_MANAGER_CACHE.keySet().removeIf(key -> key.startsWith(playerId + "|"));
        }
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(ComputerOpenPayload.TYPE, ComputerOpenPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ComputerLogUpdatePayload.TYPE, ComputerLogUpdatePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ComputerDiagnosticPayload.TYPE, ComputerDiagnosticPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ComputerExplorerPayload.TYPE, ComputerExplorerPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ComputerFlowTracePayload.TYPE, ComputerFlowTracePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                ComputerTaskManagerPayload.TYPE, ComputerTaskManagerPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ComputerActionPayload.TYPE, ComputerActionPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(ComputerActionPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            ServerLevel level = (ServerLevel) player.level();
            BlockPos pos = payload.pos();

            if (player.distanceToSqr(Vec3.atCenterOf(pos)) > 8.0D * 8.0D ||
                    !level.hasChunkAt(pos) ||
                    !level.getBlockState(pos).is(ModBlocks.COMPUTER) ||
                    !(level.getBlockEntity(pos) instanceof ComputerBlockEntity computer)) return;

            String action = payload.action();
            String file = payload.file();

            if (action.equals("task_snapshot")) {
                sendTaskManagerSnapshot(player, level, computer,
                        "force".equals(payload.code()));
                return;
            }

            if (action.equals("fleet_group_save")) {
                try {
                    JsonObject request = JsonParser.parseString(payload.code()).getAsJsonObject();
                    String name = request.get("name").getAsString();
                    JsonArray rawRobots = request.has("robots") && request.get("robots").isJsonArray()
                            ? request.getAsJsonArray("robots") : new JsonArray();
                    LinkedHashSet<UUID> accessible = new LinkedHashSet<>();
                    for (JsonElement element : rawRobots) {
                        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) continue;
                        try {
                            UUID id = UUID.fromString(element.getAsString().replaceFirst("^@", ""));
                            if (findAccessibleFleetRobot(player, level, pos, id) != null) accessible.add(id);
                        } catch (IllegalArgumentException ignored) { }
                    }
                    String updated = RobotFleetProfile.saveGroup(
                            computer.getFleetProfileJson(), name, List.copyOf(accessible));
                    if (!computer.setFleetProfileJson(updated)) throw new IllegalArgumentException("Profile could not be saved.");
                    send(player, level, computer, "", "", "FLEET GROUP SAVED: " + safeTaskText(name, 32)
                            + " (" + accessible.size() + " accessible robots)");
                    sendTaskManagerSnapshot(player, level, computer, true);
                } catch (RuntimeException exception) {
                    send(player, level, computer, "", "", "FLEET CONFIG ERROR: "
                            + safeTaskText(exception.getMessage(), 120));
                }
                return;
            }

            if (action.equals("fleet_group_delete")) {
                try {
                    String updated = RobotFleetProfile.deleteGroup(computer.getFleetProfileJson(), payload.code());
                    if (!computer.setFleetProfileJson(updated)) throw new IllegalArgumentException("Profile could not be saved.");
                    send(player, level, computer, "", "", "FLEET GROUP DELETED: " + safeTaskText(payload.code(), 32));
                    sendTaskManagerSnapshot(player, level, computer, true);
                } catch (RuntimeException exception) {
                    send(player, level, computer, "", "", "FLEET CONFIG ERROR: "
                            + safeTaskText(exception.getMessage(), 120));
                }
                return;
            }

            if (action.equals("fleet_role_save")) {
                try {
                    JsonObject request = JsonParser.parseString(payload.code()).getAsJsonObject();
                    String name = request.get("name").getAsString();
                    int minimumBattery = request.has("minimumBattery")
                            ? request.get("minimumBattery").getAsInt() : 0;
                    boolean requireIdle = !request.has("requireIdle") || request.get("requireIdle").getAsBoolean();
                    List<String> required = new ArrayList<>();
                    if (request.has("requiredUpgrades") && request.get("requiredUpgrades").isJsonArray()) {
                        for (JsonElement element : request.getAsJsonArray("requiredUpgrades")) {
                            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                                required.add(element.getAsString());
                            }
                        }
                    }
                    String updated = RobotFleetProfile.saveRole(computer.getFleetProfileJson(),
                            name, minimumBattery, required, requireIdle);
                    if (!computer.setFleetProfileJson(updated)) throw new IllegalArgumentException("Profile could not be saved.");
                    send(player, level, computer, "", "", "FLEET ROLE SAVED: " + safeTaskText(name, 32));
                    sendTaskManagerSnapshot(player, level, computer, true);
                } catch (RuntimeException exception) {
                    send(player, level, computer, "", "", "FLEET CONFIG ERROR: "
                            + safeTaskText(exception.getMessage(), 120));
                }
                return;
            }

            if (action.equals("fleet_role_delete")) {
                try {
                    String updated = RobotFleetProfile.deleteRole(computer.getFleetProfileJson(), payload.code());
                    if (!computer.setFleetProfileJson(updated)) throw new IllegalArgumentException("Profile could not be saved.");
                    send(player, level, computer, "", "", "FLEET ROLE DELETED: " + safeTaskText(payload.code(), 32));
                    sendTaskManagerSnapshot(player, level, computer, true);
                } catch (RuntimeException exception) {
                    send(player, level, computer, "", "", "FLEET CONFIG ERROR: "
                            + safeTaskText(exception.getMessage(), 120));
                }
                return;
            }

            if (action.equals("fleet_assign")) {
                assignFleetWorkflow(player, level, computer, pos, file, payload.code());
                return;
            }

            if (action.equals("refresh")) {
                ServerPlayNetworking.send(player, new ComputerExplorerPayload(
                        pos, computer.getExplorerEntries(level, player.getUUID())));
                return;
            }

            if (action.equals("open")) {
                if (file.startsWith("help/")) {
                    String helpContent = computer.readFile(file);
                    send(player, level, computer, file, helpContent,
                            helpContent == null ? "HELP DOCUMENT NOT FOUND" : "COMPUTER HELP");
                    return;
                }
                RobotRoute route = resolveRoute(player, level, pos, file);
                if (route == null) return;
                String content = route.robot().getProgramFile(route.path());
                if (content == null) return;
                send(player, level, computer, file, content, status(route.robot()));
                if (route.path().endsWith(".rflow")) {
                    String debugProfile = route.robot().getProgramFile(FlowDebugProfile.FILE_PATH);
                    String breakpoints = FlowDebugProfile.encodeBreakpointList(
                            FlowDebugProfile.breakpointsFor(debugProfile, route.path()));
                    broadcastFlowTrace(level, route.robot(), route.path(), "", "", "PROFILE",
                            0, "", "", breakpoints, "", "");
                }
                return;
            }

            if (action.equals("save")) {
                RobotRoute route = resolveRoute(player, level, pos, file);
                if (route == null) return;

                String currentContent = route.robot().getProgramFile(route.path());
                int maximumLength = route.path().endsWith(".rflow") ? 1_048_576 : 32_768;
                if (payload.code() == null || payload.code().length() > maximumLength) {
                    send(player, level, computer, file, currentContent,
                            "SAVE REJECTED: FILE SIZE LIMIT EXCEEDED");
                    return;
                }
                if (!route.robot().saveProgramFile(route.path(), payload.code())) {
                    send(player, level, computer, file, currentContent,
                            "SAVE FAILED: INVALID FILE OR ROBOT STORAGE LIMIT");
                    return;
                }

                send(player, level, computer, file, route.robot().getProgramFile(route.path()), status(route.robot()));
                if (route.path().endsWith(".py")) {
                    RobotPythonRuntime.validateSyntax(level, player, route.robot(), route.path(), payload.code());
                } else {
                    sendDiagnostic(player, pos, file, 0, "", payload.code().hashCode());
                }
                return;
            }

            if (action.equals("run") || action.equals("run_python")) {
                RobotRoute route = resolveRoute(player, level, pos, file);
                if (route == null || !route.path().equals("main.py") ||
                        payload.code() == null || payload.code().length() > 32_768) return;

                RobotEntity robot = route.robot();
                if (robot.isRunning()) {
                    send(player, level, computer, file, robot.getMainPy(), "ALREADY RUNNING");
                    return;
                }
                if (robot.isRemoteControlled()) {
                    send(player, level, computer, file, robot.getMainPy(),
                            "MANUAL CONTROL ACTIVE - EXIT THE STASIS POD TO RUN A PROGRAM");
                    return;
                }
                if (!robot.saveProgramFile("main.py", payload.code())) return;

                computer.migrateLegacyProgramTo(robot);
                robot.setLinkedComputerPos(pos);
                if (action.equals("run") &&
                        RobotMainProgramPolicy.select(robot.getProgramFiles()) == RobotMainProgramPolicy.EntryPoint.FLOW) {
                    // main.rflow is the configured default. main.py remains stored unchanged as
                    // a separate Python program and is still available through Run .py.
                    launchFlow(player, level, computer, new RobotRoute(robot, RobotMainProgramPolicy.MAIN_FLOW),
                            robot.getProgramFile(RobotMainProgramPolicy.MAIN_FLOW), file);
                    return;
                }

                robot.setLogs("");
                robot.appendLog(action.equals("run_python")
                        ? "[RUN] Explicit Python entry point started: main.py"
                        : "[RUN] Python entry point started: main.py");
                boolean started = RobotPythonRuntime.tryStart(robot, robot.getMainPy(), null, null,
                        java.util.Set.of(), player.getUUID());
                send(player, level, computer, file, robot.getMainPy(),
                        started ? robot.getRuntimeMessage() : "PROGRAM COULD NOT START");
                return;
            }

            if (action.equals("run_flow")) {
                RobotRoute route = resolveRoute(player, level, pos, file);
                if (route == null || !route.path().endsWith(".rflow") ||
                        payload.code() == null || payload.code().isBlank()) return;
                launchFlow(player, level, computer, route, payload.code(), file);
                return;
            }

            if (action.equals("debug_breakpoints")) {
                RobotRoute route = resolveRoute(player, level, pos, file);
                if (route == null || !route.path().endsWith(".rflow") || payload.code() == null) return;
                RobotEntity robot = route.robot();
                try {
                    String previous = robot.getProgramFile(FlowDebugProfile.FILE_PATH);
                    String updated = FlowDebugProfile.updateBreakpoints(previous, route.path(),
                            FlowDebugProfile.parseBreakpointList(payload.code()));
                    if (!robot.saveProgramFile(FlowDebugProfile.FILE_PATH, updated)) {
                        send(player, level, computer, file, robot.getProgramFile(route.path()),
                                "DEBUG PROFILE COULD NOT BE SAVED");
                        return;
                    }
                    String breakpoints = FlowDebugProfile.encodeBreakpointList(
                            FlowDebugProfile.breakpointsFor(updated, route.path()));
                    broadcastFlowTrace(level, robot, route.path(), "", "", "PROFILE",
                            0, "Breakpoint profile saved.", "", breakpoints, "", "");
                    send(player, level, computer, file, robot.getProgramFile(route.path()),
                            "BREAKPOINTS SAVED");
                } catch (RuntimeException exception) {
                    String error = exception.getMessage() == null ? "Invalid breakpoint profile." : exception.getMessage();
                    send(player, level, computer, file, robot.getProgramFile(route.path()), error);
                }
                return;
            }

            if (action.equals("debug_pause") || action.equals("debug_resume") || action.equals("debug_step")) {
                RobotRoute route = resolveRoute(player, level, pos, file);
                if (route == null || !route.path().endsWith(".rflow")) return;
                RobotEntity robot = route.robot();
                boolean accepted = switch (action) {
                    case "debug_pause" -> RobotPythonRuntime.pauseFlow(robot, route.path());
                    case "debug_resume" -> RobotPythonRuntime.resumeFlow(robot, route.path());
                    default -> RobotPythonRuntime.stepFlow(robot, route.path());
                };
                String result = accepted ? switch (action) {
                    case "debug_pause" -> "PAUSE REQUESTED — NEXT NODE BOUNDARY";
                    case "debug_resume" -> "DEBUGGER RESUMED";
                    default -> "STEPPING TO NEXT NODE";
                } : "NO MATCHING ACTIVE FLOW EXECUTION";
                send(player, level, computer, file, robot.getProgramFile(route.path()), result);
                return;
            }

            if (action.equals("stop")) {
                RobotRoute route = resolveRoute(player, level, pos, file);
                if (route == null) return;
                if (route.robot().isRemoteControlled()) {
                    send(player, level, computer, file, route.robot().getProgramFile(route.path()),
                            "ROBOT IS UNDER MANUAL CONTROL");
                    return;
                }
                RobotPythonRuntime.stop(route.robot());
                send(player, level, computer, virtualPath(route.robot(), "main.py"),
                        route.robot().getMainPy(), status(route.robot()));
                return;
            }

            if (action.equals("task_restart")) {
                RobotRoute requested = resolveRoute(player, level, pos, file);
                if (requested == null) return;
                RobotEntity robot = requested.robot();
                if (robot.isRemoteControlled()) {
                    send(player, level, computer, file, robot.getProgramFile(requested.path()),
                            "ROBOT IS UNDER MANUAL CONTROL");
                    return;
                }

                // Restart the active saved workflow when possible; otherwise select the robot's
                // configured main entry point. A queued run is cancelled before being relaunched.
                RobotPythonRuntime.stop(robot);
                computer.migrateLegacyProgramTo(robot);
                robot.setLinkedComputerPos(pos);
                String restartPath;
                if (requested.path().endsWith(".rflow") || requested.path().equals("main.py")) {
                    // Preserve an explicitly running main.py even when main.rflow is the default.
                    restartPath = requested.path();
                } else {
                    restartPath = RobotMainProgramPolicy.select(robot.getProgramFiles()) ==
                            RobotMainProgramPolicy.EntryPoint.FLOW
                            ? RobotMainProgramPolicy.MAIN_FLOW : RobotMainProgramPolicy.MAIN_PYTHON;
                }
                if (restartPath.endsWith(".rflow")) {
                    String document = robot.getProgramFile(restartPath);
                    if (document == null) {
                        send(player, level, computer, file, "", "WORKFLOW NOT FOUND");
                    } else {
                        launchFlow(player, level, computer, new RobotRoute(robot, restartPath),
                                document, virtualPath(robot, restartPath));
                    }
                } else {
                    String source = robot.getProgramFile(RobotMainProgramPolicy.MAIN_PYTHON);
                    if (source == null || source.length() > 32_768) {
                        send(player, level, computer, file, "", "PYTHON ENTRY POINT NOT FOUND");
                    } else {
                        robot.setLogs("");
                        robot.appendLog("[RUN] Restart requested from RobOS Task Manager.");
                        boolean started = RobotPythonRuntime.tryStart(robot, source, null, null,
                                java.util.Set.of(), player.getUUID());
                        send(player, level, computer, virtualPath(robot, RobotMainProgramPolicy.MAIN_PYTHON),
                                source, started ? robot.getRuntimeMessage() : "PROGRAM COULD NOT START");
                    }
                }
                sendTaskManagerSnapshot(player, level, computer, true);
                return;
            }

            if (action.equals("create_file")) {
                String newPath = withDefaultExtension(file, true);
                RobotRoute route = resolveRoute(player, level, pos, newPath);
                if (route == null || !route.robot().createProgramFile(route.path())) return;
                send(player, level, computer, newPath, route.robot().getProgramFile(route.path()),
                        "CREATED " + route.path());
                return;
            }

            if (action.equals("create_dir")) {
                String newPath = withDefaultExtension(file, false);
                RobotRoute route = resolveRoute(player, level, pos, newPath);
                if (route == null || !route.robot().createProgramDirectory(route.path())) return;
                String activeFile = safeActiveFile(route.robot(), payload.code());
                send(player, level, computer, activeFile, route.robot().getProgramFile(relativePath(activeFile)),
                        "FOLDER CREATED");
                return;
            }

            if (action.equals("move")) {
                RobotRoute source = resolveRoute(player, level, pos, file);
                if (source == null) return;
                String rootPrefix = "@" + source.robot().getUUID() + "/";
                if (payload.code() == null || !payload.code().startsWith(rootPrefix)) return;
                String targetDirectory = payload.code().substring(rootPrefix.length());
                if (!source.robot().moveProgramPath(source.path(), targetDirectory)) return;
                String activeFile = virtualPath(source.robot(), "main.py");
                send(player, level, computer, activeFile, source.robot().getMainPy(),
                        "FILE MOVED");
                return;
            }

            if (action.equals("delete")) {
                RobotRoute route = resolveRoute(player, level, pos, file);
                if (route == null || !route.robot().deleteProgramPath(route.path())) return;
                String activeFile = safeActiveFile(route.robot(), payload.code());
                String content = route.robot().getProgramFile(relativePath(activeFile));
                send(player, level, computer, activeFile, content == null ? "" : content, "DELETED " + route.path());
            }
        });
    }

    private static void launchFlow(ServerPlayer player, ServerLevel level,
                                   ComputerBlockEntity computer, RobotRoute route,
                                   String submittedDocument, String responseFile) {
        RobotEntity robot = route.robot();
        // Computer packets carry an @UUID/ virtual path; RobotEntity stores only the relative path.
        String responsePath = relativePath(responseFile);
        String responseContent = robot.getProgramFile(responsePath);
        if (robot.isRunning()) {
            send(player, level, computer, responseFile, responseContent, "ALREADY RUNNING");
            return;
        }
        if (robot.isRemoteControlled()) {
            send(player, level, computer, responseFile, responseContent,
                    "MANUAL CONTROL ACTIVE - EXIT THE STASIS POD TO RUN A PROGRAM");
            return;
        }

        FlowExecutionService.PreparedFlow prepared;
        try {
            prepared = FlowExecutionService.prepare(submittedDocument,
                    RobotExecutionConfig.flowLimits(), RobotExecutionConfig.flowCompilerOptions(),
                    robot::getProgramFile);
        } catch (RuntimeException exception) {
            String error;
            FlowDiagnostic failedDiagnostic = null;
            if (exception instanceof FlowCompilationException flowException) {
                failedDiagnostic = flowException.diagnostics().stream()
                        .filter(diagnostic -> diagnostic.severity() == FlowDiagnostic.Severity.ERROR)
                        .findFirst().orElse(null);
                error = failedDiagnostic == null ? flowException.getMessage()
                        : failedDiagnostic.code() + ": " + failedDiagnostic.message();
            } else {
                error = exception.getMessage();
            }
            if (error == null || error.isBlank()) error = "Workflow was rejected by the server.";
            error = error.replace('\r', ' ').replace('\n', ' ');
            error = error.substring(0, Math.min(error.length(), 180));
            robot.appendLog("[FLOW] Rejected: " + error);
            if (failedDiagnostic != null && failedDiagnostic.nodeId() != null) {
                broadcastFlowTrace(level, robot, route.path(), failedDiagnostic.nodeId(), "",
                        "FAILED", 0, error, FlowDiagnosticAdvisor.suggestion(error));
            }
            send(player, level, computer, responseFile, responseContent, "FLOW REJECTED: " + error);
            return;
        }

        // Persist only the exact normalized graph that passed server validation and compilation.
        String storedDocument = prepared.storedDocument();
        if (!robot.saveProgramFile(route.path(), storedDocument)) {
            send(player, level, computer, responseFile, responseContent, "WORKFLOW COULD NOT BE SAVED");
            return;
        }

        computer.migrateLegacyProgramTo(robot);
        robot.setLinkedComputerPos(computer.getBlockPos());
        robot.setLogs("");
        robot.appendLog("[RUN] Server-validated visual workflow started: " + route.path());
        String debugProfile = robot.getProgramFile(FlowDebugProfile.FILE_PATH);
        java.util.Set<String> breakpoints = FlowDebugProfile.breakpointsFor(debugProfile, route.path());
        boolean started = RobotPythonRuntime.tryStart(robot, prepared.compilation().source(),
                prepared.compilation().lineToNodeId(), route.path(), breakpoints, player.getUUID());
        if (!started) {
            send(player, level, computer, responseFile, responseContent, "FLOW COULD NOT START");
            return;
        }

        String updatedResponse = responsePath.equals(route.path())
                ? storedDocument : robot.getProgramFile(responsePath);
        send(player, level, computer, responseFile, updatedResponse, robot.getRuntimeMessage());
    }


    private static void assignFleetWorkflow(ServerPlayer player, ServerLevel level,
                                             ComputerBlockEntity computer, BlockPos computerPos,
                                             String sourceVirtualPath, String requestJson) {
        int started = 0;
        int skipped = 0;
        int duplicates = 0;
        int failed = 0;
        try {
            JsonObject request = JsonParser.parseString(requestJson).getAsJsonObject();
            String groupName = request.get("group").getAsString();
            String roleName = request.get("role").getAsString();
            UUID requestId = UUID.fromString(request.get("requestId").getAsString());
            RobotRoute sourceRoute = resolveRoute(player, level, computerPos, sourceVirtualPath);
            if (sourceRoute == null || !sourceRoute.path().endsWith(".rflow")) {
                throw new IllegalArgumentException("Open an accessible .rflow workflow before assigning fleet tasks.");
            }
            String document = sourceRoute.robot().getProgramFile(sourceRoute.path());
            if (document == null || document.isBlank()) {
                throw new IllegalArgumentException("The source workflow could not be read.");
            }

            RobotFleetProfile.Profile profile = RobotFleetProfile.parse(computer.getFleetProfileJson());
            RobotFleetProfile.Group group = RobotFleetProfile.findGroup(profile, groupName);
            RobotFleetProfile.Role role = RobotFleetProfile.findRole(profile, roleName);
            if (group == null) throw new IllegalArgumentException("Fleet group not found: " + groupName);
            if (role == null) throw new IllegalArgumentException("Fleet role not found: " + roleName);

            for (String robotId : group.robotIds()) {
                UUID targetId;
                try {
                    targetId = UUID.fromString(robotId);
                } catch (IllegalArgumentException ignored) {
                    skipped++;
                    continue;
                }

                // Preserve the summary semantics for previously delivered targets even when
                // they are currently offline or outside this computer's discovery range.
                if (RobotFleetProfile.wasTaskDelivered(computer.getFleetProfileJson(), requestId, targetId)) {
                    duplicates++;
                    continue;
                }

                RobotEntity target = findAccessibleFleetRobot(player, level, computerPos, targetId);
                if (target == null) {
                    skipped++;
                    continue;
                }

                UUID fleetTaskId = RobotFleetCoordinator.taskId(requestId, targetId);
                RobotFleetAssignmentService.Result assignment = RobotFleetAssignmentService.assign(
                        targetId, player.getUUID(), requestId, fleetTaskId, role,
                        new RobotFleetAssignmentService.ProfileStore() {
                            @Override
                            public String read() {
                                return computer.getFleetProfileJson();
                            }

                            @Override
                            public boolean persist(String profileJson) {
                                return computer.setFleetProfileJson(profileJson);
                            }
                        },
                        new RobotFleetAssignmentService.LeaseAccess() {
                            @Override
                            public RobotFleetLeaseRegistry.Claim claim() {
                                return RobotFleetCoordinator.claim(level, target, player.getUUID(), requestId);
                            }

                            @Override
                            public void release() {
                                RobotFleetCoordinator.release(level, target, player.getUUID(), requestId);
                            }
                        },
                        new RobotFleetAssignmentService.TargetAdapter<FlowExecutionService.PreparedFlow>() {
                            @Override
                            public RobotFleetAssignmentPolicy.Candidate candidate() {
                                int batteryPercent = RobotFleetAssignmentPolicy.batteryPercentFloor(
                                        target.getBatteryLevel(), target.getBatteryCapacity());
                                Set<String> installedUpgrades = new LinkedHashSet<>();
                                for (RobotUpgrade upgrade : RobotUpgrade.values()) {
                                    if (target.hasUpgrade(upgrade)) installedUpgrades.add(upgrade.id());
                                }
                                return new RobotFleetAssignmentPolicy.Candidate(true, true,
                                        target.isRunning(), target.isRemoteControlled(),
                                        target.isPerformingAction(), batteryPercent, installedUpgrades);
                            }

                            @Override
                            public FlowExecutionService.PreparedFlow prepare() {
                                return FlowExecutionService.prepare(document,
                                        RobotExecutionConfig.flowLimits(),
                                        RobotExecutionConfig.flowCompilerOptions(),
                                        target::getProgramFile);
                            }

                            @Override
                            public String previousWorkflow() {
                                // Keep the legacy migration and computer link at the same point
                                // as the former packet implementation: only after validation.
                                computer.migrateLegacyProgramTo(target);
                                target.setLinkedComputerPos(computerPos);
                                target.setLogs("");
                                target.appendLog("[FLEET] Preparing validated workflow " + sourceRoute.path()
                                        + " for fleet group '" + safeTaskText(groupName, 32) + "'.");
                                return target.getProgramFile(sourceRoute.path());
                            }

                            @Override
                            public String storedWorkflow(FlowExecutionService.PreparedFlow prepared) {
                                return prepared.storedDocument();
                            }

                            @Override
                            public boolean saveWorkflow(String documentToSave) {
                                return target.saveProgramFile(sourceRoute.path(), documentToSave);
                            }

                            @Override
                            public boolean restoreWorkflow(String previousDocument) {
                                return previousDocument == null
                                        ? target.deleteProgramPath(sourceRoute.path())
                                        : target.saveProgramFile(sourceRoute.path(), previousDocument);
                            }

                            @Override
                            public boolean start(FlowExecutionService.PreparedFlow prepared, UUID taskId) {
                                Set<String> breakpoints = FlowDebugProfile.breakpointsFor(
                                        target.getProgramFile(FlowDebugProfile.FILE_PATH), sourceRoute.path());
                                return RobotPythonRuntime.tryStart(target,
                                        prepared.compilation().source(),
                                        prepared.compilation().lineToNodeId(),
                                        sourceRoute.path(), breakpoints, player.getUUID(), taskId);
                            }
                        });

                switch (assignment.status()) {
                    case STARTED -> {
                        started++;
                        target.appendLog("[FLEET] Assigned validated workflow " + sourceRoute.path()
                                + " from fleet group '" + safeTaskText(groupName, 32) + "'.");
                    }
                    case DUPLICATE -> {
                        duplicates++;
                        target.appendLog("[FLEET] " + safeTaskText(assignment.message(), 180));
                    }
                    case SKIPPED -> {
                        skipped++;
                        target.appendLog("[FLEET] " + safeTaskText(assignment.message(), 180));
                    }
                    case FAILED -> {
                        failed++;
                        target.appendLog("[FLEET] " + safeTaskText(assignment.message(), 180));
                    }
                    case ROLLBACK_FAILED -> {
                        failed++;
                        target.appendLog("[FLEET] " + safeTaskText(assignment.message(), 180));
                        target.appendLog("[FLEET] Critical: workflow or delivery rollback failed; inspect this robot and the computer profile before retrying.");
                    }
                }
            }
        } catch (RuntimeException exception) {
            send(player, level, computer, "", "",
                    "FLEET ASSIGNMENT ERROR: " + safeTaskText(exception.getMessage(), 130));
            sendTaskManagerSnapshot(player, level, computer, true);
            return;
        }
        String summary = "FLEET ASSIGNMENT · STARTED " + started
                + " · SKIPPED " + skipped + " · DUPLICATE " + duplicates + " · FAILED " + failed;
        send(player, level, computer, "", "", summary);
        sendTaskManagerSnapshot(player, level, computer, true);
    }

    private static RobotEntity findAccessibleFleetRobot(ServerPlayer player, ServerLevel level,
                                                         BlockPos computerPos, UUID robotId) {
        if (player == null || level == null || computerPos == null || robotId == null) return null;
        Vec3 center = Vec3.atCenterOf(computerPos);
        return level.getEntitiesOfClass(
                        RobotEntity.class, new AABB(computerPos).inflate(35.0D),
                        candidate -> candidate.getUUID().equals(robotId)
                                && dev.silverwall.programmablerobot.interaction.RobotDiscoveryPolicy.isVisible(
                                    candidate.isAlive(), candidate.canBeAccessedBy(player.getUUID()),
                                    candidate.hasUpgrade(RobotUpgrade.ANTENNA),
                                    candidate.position().distanceToSqr(center)))
                .stream().findFirst().orElse(null);
    }

    private static String withDefaultExtension(String requested, boolean file) {
        if (requested == null || requested.isBlank() || requested.length() > 128 ||
                requested.startsWith("/") || requested.contains("\\\\") ||
                requested.contains("..") || requested.contains(":")) return null;
        String path = requested.strip();
        if (file && !path.endsWith(".py") && !path.endsWith(".txt") &&
                !path.endsWith(".json") && !path.endsWith(".rtf") && !path.endsWith(".rflow")) path += ".py";
        return path;
    }

    private static String safeActiveFile(RobotEntity robot, String requested) {
        RobotRoute route = routeForRobot(robot, requested);
        return route == null ? virtualPath(robot, "main.py") : requested;
    }

    private static String relativePath(String virtualPath) {
        int slash = virtualPath == null ? -1 : virtualPath.indexOf('/');
        return slash < 0 ? "" : virtualPath.substring(slash + 1);
    }

    private static RobotRoute routeForRobot(RobotEntity robot, String virtualPath) {
        if (robot == null || virtualPath == null) return null;
        String prefix = "@" + robot.getUUID() + "/";
        if (!virtualPath.startsWith(prefix)) return null;
        String relative = virtualPath.substring(prefix.length());
        if (relative.isBlank() || relative.length() > 128 || relative.contains("..") ||
                relative.startsWith("/") || relative.contains("\\\\") ||
                !relative.matches("[A-Za-z0-9 _./-]+")) return null;
        return new RobotRoute(robot, relative);
    }

    private static RobotRoute resolveRoute(ServerPlayer player, ServerLevel level,
                                            BlockPos computerPos, String virtualPath) {
        if (virtualPath == null || !virtualPath.startsWith("@")) return null;
        int slash = virtualPath.indexOf('/');
        if (slash < 2) return null;
        UUID uuid;
        try {
            uuid = UUID.fromString(virtualPath.substring(1, slash));
        } catch (IllegalArgumentException exception) {
            return null;
        }
        Vec3 center = Vec3.atCenterOf(computerPos);
        RobotEntity robot = level.getEntitiesOfClass(
                        RobotEntity.class, new AABB(computerPos).inflate(35.0D),
                        candidate -> candidate.getUUID().equals(uuid)
                                && dev.silverwall.programmablerobot.interaction.RobotDiscoveryPolicy.isVisible(
                                    candidate.isAlive(), candidate.canBeAccessedBy(player.getUUID()),
                                    candidate.hasUpgrade(RobotUpgrade.ANTENNA),
                                    candidate.position().distanceToSqr(center)))
                .stream().findFirst().orElse(null);
        if (robot == null) return null;
        RobotRoute route = routeForRobot(robot, virtualPath);
        if (route == null) return null;
        robot.setLinkedComputerPos(computerPos);
        if (level.getBlockEntity(computerPos) instanceof ComputerBlockEntity computer) {
            computer.migrateLegacyProgramTo(robot);
        }
        return route;
    }

    public static String virtualPath(RobotEntity robot, String relativePath) {
        String safe = relativePath == null || relativePath.isBlank() ? "main.py" : relativePath;
        return "@" + robot.getUUID() + "/" + safe;
    }

    private static String status(RobotEntity robot) {
        return robot == null ? "NO ROBOT CONNECTED" : robot.getRuntimeMessage();
    }

    public static void broadcastLogUpdate(ServerLevel level, BlockPos pos, RobotEntity robot) {
        if (level == null || pos == null || robot == null || !level.hasChunkAt(pos) ||
                !(level.getBlockEntity(pos) instanceof ComputerBlockEntity computer)) return;
        String file = virtualPath(robot, "logs/latest.log");
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(Vec3.atCenterOf(pos)) <= 8.0D * 8.0D &&
                    robot.canBeAccessedBy(player.getUUID())) {
                ServerPlayNetworking.send(player, new ComputerLogUpdatePayload(
                        pos, file, robot.getLogs(), status(robot),
                        computer.getExplorerEntries(level, player.getUUID())));
            }
        }
    }

    public static void refreshComputerExplorer(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.hasChunkAt(pos) ||
                !(level.getBlockEntity(pos) instanceof ComputerBlockEntity computer)) return;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(Vec3.atCenterOf(pos)) <= 8.0D * 8.0D) {
                ServerPlayNetworking.send(player, new ComputerExplorerPayload(
                        pos, computer.getExplorerEntries(level, player.getUUID())));
            }
        }
    }

    public static void sendDiagnostic(ServerPlayer player, BlockPos pos, String file,
                                       int line, String message, int revision) {
        if (player == null || player.isRemoved()) return;
        ServerPlayNetworking.send(player, new ComputerDiagnosticPayload(
                pos, file, Math.max(0, line),
                message == null ? "" : message.substring(0, Math.min(message.length(), 240)),
                revision
        ));
    }

    public static void broadcastDiagnostic(ServerLevel level, BlockPos pos, String file,
                                            int line, String message, int revision) {
        if (level == null || pos == null) return;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(Vec3.atCenterOf(pos)) <= 8.0D * 8.0D) {
                sendDiagnostic(player, pos, file, line, message, revision);
            }
        }
    }

    /** Compatibility trace broadcast without debugger metadata. */
    public static void broadcastFlowTrace(ServerLevel level, RobotEntity robot, String flowFile,
                                          String activeNodeId, String previousNodeId, String state,
                                          int line, String message, String suggestion) {
        broadcastFlowTrace(level, robot, flowFile, activeNodeId, previousNodeId, state,
                line, message, suggestion, "", "", "");
    }

    /** Broadcasts trace/debug data only to players allowed to inspect this robot. */
    public static void broadcastFlowTrace(ServerLevel level, RobotEntity robot, String flowFile,
                                          String activeNodeId, String previousNodeId, String state,
                                          int line, String message, String suggestion,
                                          String breakpoints, String watches, String history) {
        if (level == null || robot == null || robot.isRemoved()) return;
        BlockPos pos = robot.getLinkedComputerPos();
        if (pos == null || !level.hasChunkAt(pos) ||
                !(level.getBlockEntity(pos) instanceof ComputerBlockEntity)) return;

        String file = virtualPath(robot, flowFile);
        ComputerFlowTracePayload payload = new ComputerFlowTracePayload(
                pos, file, activeNodeId, previousNodeId, state, line, message, suggestion,
                breakpoints, watches, history);
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(Vec3.atCenterOf(pos)) <= 8.0D * 8.0D &&
                    robot.canBeAccessedBy(player.getUUID())) {
                ServerPlayNetworking.send(player, payload);
            }
        }
    }

    private static void sendTaskManagerSnapshot(ServerPlayer player, ServerLevel level,
                                                 ComputerBlockEntity computer, boolean force) {
        if (player == null || player.isRemoved() || level == null || computer == null) return;

        RobotPythonRuntime.SchedulerSnapshot scheduler = RobotPythonRuntime.schedulerSnapshot();
        JsonObject snapshot = new JsonObject();
        snapshot.addProperty("activeWorkers", scheduler.activeWorkers());
        snapshot.addProperty("workerCapacity", scheduler.workerCapacity());
        snapshot.addProperty("queuedRuns", scheduler.queuedRuns());
        snapshot.addProperty("queueCapacity", scheduler.queueCapacity());

        RobotFleetProfile.Profile fleet = RobotFleetProfile.parse(computer.getFleetProfileJson());
        JsonArray groups = new JsonArray();
        for (RobotFleetProfile.Group group : fleet.groups()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("name", group.name());
            JsonArray members = new JsonArray();
            group.robotIds().forEach(members::add);
            entry.add("robots", members);
            groups.add(entry);
        }
        snapshot.add("groups", groups);
        JsonArray roles = new JsonArray();
        for (RobotFleetProfile.Role role : fleet.roles()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("name", role.name());
            entry.addProperty("minimumBattery", role.minimumBatteryPercent());
            entry.addProperty("requireIdle", role.requireIdle());
            JsonArray required = new JsonArray();
            role.requiredUpgrades().forEach(required::add);
            entry.add("requiredUpgrades", required);
            roles.add(entry);
        }
        snapshot.add("roles", roles);

        Vec3 center = Vec3.atCenterOf(computer.getBlockPos());
        List<RobotEntity> nearby = level.getEntitiesOfClass(
                        RobotEntity.class, new AABB(computer.getBlockPos()).inflate(35.0D),
                        robot -> dev.silverwall.programmablerobot.interaction.RobotDiscoveryPolicy.isVisible(
                                robot.isAlive(), robot.canBeAccessedBy(player.getUUID()),
                                robot.hasUpgrade(RobotUpgrade.ANTENNA),
                                robot.position().distanceToSqr(center)))
                .stream()
                .sorted(java.util.Comparator.comparing(
                        RobotEntity::getRobotName, String.CASE_INSENSITIVE_ORDER))
                .limit(24)
                .toList();

        JsonArray entries = new JsonArray();
        for (RobotEntity robot : nearby) {
            RobotPythonRuntime.ProcessSnapshot process = RobotPythonRuntime.processSnapshot(robot);
            String defaultEntry = RobotMainProgramPolicy.select(robot.getProgramFiles()) ==
                    RobotMainProgramPolicy.EntryPoint.FLOW
                    ? RobotMainProgramPolicy.MAIN_FLOW : RobotMainProgramPolicy.MAIN_PYTHON;
            String programFile = process.programFile() == null || process.programFile().isBlank()
                    ? defaultEntry : process.programFile();
            String runtimeMessage = safeTaskText(robot.getRuntimeMessage(), 180);
            String processState = process.state() == null || process.state().isBlank()
                    ? (robot.isRemoteControlled() ? "MANUAL" : runtimeMessage)
                    : process.state();
            if (processState.isBlank()) processState = "IDLE";

            String logs = robot.getLogs();
            String recentLog = lastLogLine(logs, false);
            String lastError = lastLogLine(logs, true);
            if (lastError.isBlank() &&
                    (runtimeMessage.startsWith("ERROR") || runtimeMessage.startsWith("FLOW REJECTED") ||
                            runtimeMessage.contains("QUEUE FULL"))) {
                lastError = runtimeMessage;
            }

            int battery = Math.round(100.0F * robot.getBatteryLevel() /
                    Math.max(1, robot.getBatteryCapacity()));
            JsonObject entry = new JsonObject();
            entry.addProperty("root", "@" + robot.getUUID());
            entry.addProperty("name", safeTaskText(robot.getRobotName(), 48));
            entry.addProperty("color", safeTaskText(robot.getRobotColor(), 24));
            entry.addProperty("battery", Math.max(0, Math.min(100, battery)));
            entry.addProperty("charging", robot.isCharging());
            entry.addProperty("remote", robot.isRemoteControlled());
            entry.addProperty("state", safeTaskText(processState, 32));
            entry.addProperty("programFile", safeTaskText(programFile, 128));
            entry.addProperty("defaultEntry", defaultEntry);
            entry.addProperty("runtimeMillis", Math.max(0L, process.elapsedMillis()));
            entry.addProperty("queuePosition", Math.max(0, process.queuePosition()));
            entry.addProperty("activeNode", safeTaskText(process.activeNodeId(), 80));
            entry.addProperty("recentLog", recentLog);
            entry.addProperty("lastError", lastError);
            entry.addProperty("lastEvent", safeTaskText(robot.getAutomationLastEvent(), 80));
            entry.addProperty("lastOutcome", safeTaskText(robot.getAutomationLastOutcome(), 120));
            List<String> upgrades = new ArrayList<>();
            for (RobotUpgrade upgrade : RobotUpgrade.values()) {
                if (robot.hasUpgrade(upgrade)) upgrades.add(upgrade.id());
            }
            entry.addProperty("upgrades", String.join(",", upgrades));
            entries.add(entry);
        }
        snapshot.add("robots", entries);

        String encoded = TASK_MANAGER_GSON.toJson(snapshot);
        if (encoded.length() > ComputerTaskManagerPayload.MAX_SNAPSHOT_CHARS) {
            // Keep the most useful recent entries rather than risk an oversized custom payload.
            while (entries.size() > 8 && encoded.length() > ComputerTaskManagerPayload.MAX_SNAPSHOT_CHARS) {
                entries.remove(entries.size() - 1);
                encoded = TASK_MANAGER_GSON.toJson(snapshot);
            }
        }
        if (encoded.length() > ComputerTaskManagerPayload.MAX_SNAPSHOT_CHARS) return;

        String cacheKey = player.getUUID() + "|" + computer.getBlockPos().asLong();
        boolean changed;
        synchronized (TASK_MANAGER_CACHE) {
            String previous = TASK_MANAGER_CACHE.get(cacheKey);
            changed = force || previous == null || !previous.equals(encoded);
            if (changed) TASK_MANAGER_CACHE.put(cacheKey, encoded);
        }
        if (changed) {
            ServerPlayNetworking.send(player, new ComputerTaskManagerPayload(
                    computer.getBlockPos(), encoded));
        }
    }

    private static String lastLogLine(String logs, boolean errorOnly) {
        if (logs == null || logs.isBlank()) return "";
        String[] lines = logs.split("\\R");
        for (int i = lines.length - 1; i >= 0; i--) {
            String line = lines[i].strip();
            if (line.isBlank()) continue;
            if (errorOnly && !line.contains("[ERROR]")) continue;
            return safeTaskText(line, errorOnly ? 180 : 140);
        }
        return "";
    }

    private static String safeTaskText(String value, int maximum) {
        if (value == null) return "";
        String safe = value.replace('|', '/').replace('\r', ' ').replace('\n', ' ').strip();
        return safe.substring(0, Math.min(maximum, safe.length()));
    }

    private static void send(ServerPlayer player, ServerLevel level, ComputerBlockEntity computer,
                             String file, String content, String status) {
        ServerPlayNetworking.send(player, new ComputerOpenPayload(
                computer.getBlockPos(), file, content == null ? "" : content,
                status == null ? "UNKNOWN" : status,
                computer.getExplorerEntries(level, player.getUUID())));
    }

    private record RobotRoute(RobotEntity robot, String path) {}
}
