package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.block.ComputerBlockEntity;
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
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public final class RobotNetworking {
    private RobotNetworking() {}

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(ComputerOpenPayload.TYPE, ComputerOpenPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ComputerLogUpdatePayload.TYPE, ComputerLogUpdatePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ComputerDiagnosticPayload.TYPE, ComputerDiagnosticPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ComputerExplorerPayload.TYPE, ComputerExplorerPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ComputerFlowTracePayload.TYPE, ComputerFlowTracePayload.CODEC);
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
                if (route == null || payload.code().length() >
                        (route.path().endsWith(".rflow") ? 1_048_576 : 32_768) ||
                        !route.robot().saveProgramFile(route.path(), payload.code())) return;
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
                        candidate -> candidate.getUUID().equals(uuid) &&
                                candidate.canBeAccessedBy(player.getUUID()) &&
                                candidate.position().distanceToSqr(center) <=
                                        (candidate.hasUpgrade(dev.silverwall.programmablerobot.upgrade.RobotUpgrade.ANTENNA)
                                                ? 35.0D * 35.0D : 3.0D * 3.0D))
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

    private static void send(ServerPlayer player, ServerLevel level, ComputerBlockEntity computer,
                             String file, String content, String status) {
        ServerPlayNetworking.send(player, new ComputerOpenPayload(
                computer.getBlockPos(), file, content == null ? "" : content,
                status == null ? "UNKNOWN" : status,
                computer.getExplorerEntries(level, player.getUUID())));
    }

    private record RobotRoute(RobotEntity robot, String path) {}
}
