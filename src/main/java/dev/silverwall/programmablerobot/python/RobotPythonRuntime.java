package dev.silverwall.programmablerobot.python;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.block.ComputerBlockEntity;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.flow.runtime.FlowDiagnosticAdvisor;
import dev.silverwall.programmablerobot.flow.runtime.FlowTraceTracker;
import dev.silverwall.programmablerobot.flow.runtime.FlowDebugSession;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.level.ServerLevel;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.SourceSection;
import org.graalvm.polyglot.Value;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class RobotPythonRuntime {
    private static final ThreadPoolExecutor EXECUTOR = RobotRuntimeScheduler.create();
    private static final ThreadPoolExecutor VALIDATION_EXECUTOR =
            RobotRuntimeScheduler.createValidationExecutor();
    private static final ConcurrentHashMap<UUID, RunState> RUNS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, AtomicInteger> VALIDATION_TOKENS = new ConcurrentHashMap<>();

    private static final String PRELUDE = """
            import json as _json
            import sys as _sys
            import importlib.abc as _abc
            import importlib.util as _util

            move = robot.move
            jetpack = robot.jetpack
            up = robot.up
            down = robot.down
            walk_force = robot.walk_force
            look = robot.look
            looking = robot.looking
            hit = robot.hit
            break_block = robot.break_block
            mine = robot.break_block
            harvest = robot.harvest
            plant = robot.plant
            home = robot.home
            use = robot.use
            fix_position = robot.fix_position
            place_block = robot.place_block
            surround = lambda: _json.loads(robot.surroundJson())
            jump = robot.jump
            detect = robot.detect
            inspect = lambda direction="front": _json.loads(robot.inspectJson(str(direction)))
            can_move = robot.canMove
            scan_entities = lambda radius=5: _json.loads(robot.scanEntitiesJson(int(radius)))
            scan_blocks = lambda block_id, radius=32: _json.loads(robot.scanBlocksJson(str(block_id), int(radius)))
            move_to = lambda x, y, z, timeout=30: robot.moveTo(int(x), int(y), int(z), int(timeout))
            def follow_path(points):
                for point in points:
                    if isinstance(point, dict):
                        x, y, z = point.get("x"), point.get("y"), point.get("z")
                    else:
                        x, y, z = point[0], point[1], point[2]
                    if not robot.moveTo(int(x), int(y), int(z)):
                        return False
                return True
            battery = robot.battery
            ischarging = robot.isCharging
            sit = robot.sit
            dance = robot.dance
            wander = lambda seconds=0: robot.wander(int(seconds))
            stop_wander = robot.stopWander
            def inv(item=None):
                if item is None:
                    return _json.loads(robot.invJson())
                return robot.countItem(str(item))
            def has(item=None):
                if item is None:
                    return robot.hasItems()
                return robot.hasItem(str(item))
            has_item = has
            has_items = lambda: robot.hasItems()
            read_file = robot.read_file
            coords = lambda: _json.loads(robot.coordsJson())
            drop = robot.drop
            equip = robot.equip
            transfer = robot.transfer
            craft = robot.craft
            retry_action = robot.retryAction
            recover = robot.recover
            gps_mark = robot.gpsMark
            gps_get = robot.gpsGetJson
            gps_list = lambda: _json.loads(robot.gpsListJson())
            route_begin = robot.routeBegin
            route_add = robot.routeAdd
            route_follow = robot.routeFollow
            route_clear = robot.routeClear
            route_list = lambda: _json.loads(robot.routeListJson())
            sleep = robot.sleep
            log = robot.log
            name = robot.name
            say = robot.say
            wget = lambda url, path="main.py": robot.wget(str(url), path)
            pastebin = lambda code, path="main.py": robot.pastebin(str(code), path)

            class _RobotModuleLoader(_abc.Loader):
                def __init__(self, source):
                    self.source = source
                def create_module(self, spec):
                    return None
                def exec_module(self, module):
                    exec(compile(self.source, "robot://" + module.__spec__.origin, "exec"), module.__dict__)

            class _RobotModuleFinder(_abc.MetaPathFinder):
                def find_spec(self, fullname, path=None, target=None):
                    relative = fullname.replace(".", "/")
                    for candidate in ("modules/" + relative + ".py", relative + ".py"):
                        source = robot.read_file(candidate)
                        if source is not None:
                            loader = _RobotModuleLoader(source)
                            return _util.spec_from_loader(fullname, loader, origin=candidate)
                    return None

            _sys.meta_path.insert(0, _RobotModuleFinder())

            # Pace only robot-owned source files; leave Python's standard library alone.
            _ROBOT_LINE_DELAY_ENABLED = bool(_robot_line_delay_enabled)
            del _robot_line_delay_enabled
            _FLOW_TRACE_ENABLED = bool(_robot_flow_trace_enabled)
            _FLOW_TRACE = _robot_flow_trace
            del _robot_flow_trace_enabled
            del _robot_flow_trace

            # Every generated Flow loop consumes this shared per-run budget.
            _FLOW_MAX_ITERATIONS = int(_robot_flow_max_iterations)
            del _robot_flow_max_iterations
            _FLOW_ITERATIONS = 0

            def _flow_tick():
                global _FLOW_ITERATIONS
                _FLOW_ITERATIONS += 1
                if _FLOW_ITERATIONS > _FLOW_MAX_ITERATIONS:
                    raise RuntimeError("RobOS Flow stopped: loop iteration budget exceeded")

            def _robot_flow_watch_snapshot(frame):
                snapshot = {}
                try:
                    for variable_name, variable_value in frame.f_locals.items():
                        if not isinstance(variable_name, str) or not variable_name:
                            continue
                        if isinstance(variable_value, bool):
                            kind = "bool"
                        elif isinstance(variable_value, (int, float)):
                            kind = "num"
                        elif isinstance(variable_value, str):
                            kind = "str"
                        elif variable_value is None:
                            kind = "null"
                        else:
                            continue
                        snapshot[variable_name] = kind + ":" + repr(variable_value)[:90]
                        if len(snapshot) >= 12:
                            break
                except Exception:
                    return "{}"
                return _json.dumps(snapshot)

            def _robot_execution_trace(frame, event, arg):
                filename = frame.f_code.co_filename
                if filename == "main.py" or filename.startswith("robot://"):
                    if event == "line":
                        if filename == "main.py" and _FLOW_TRACE_ENABLED:
                            _FLOW_TRACE.onLine(frame.f_lineno, _robot_flow_watch_snapshot(frame))
                        if _ROBOT_LINE_DELAY_ENABLED:
                            robot.throttleExecutionStep()
                    return _robot_execution_trace
                return None

            if _ROBOT_LINE_DELAY_ENABLED or _FLOW_TRACE_ENABLED:
                _sys.settrace(_robot_execution_trace)
            """;

    private RobotPythonRuntime() {}

    /**
     * Parse Python source away from the server tick. Older validation jobs are
     * discarded so their results cannot overwrite diagnostics for newer edits.
     */
    public static void validateSyntax(ServerLevel level, net.minecraft.server.level.ServerPlayer player,
                                      RobotEntity robot, String file, String code) {
        String key = level.dimension().toString() + ":" + robot.getUUID() + ":" + file;
        AtomicInteger token = VALIDATION_TOKENS.computeIfAbsent(key, ignored -> new AtomicInteger());
        int validationToken = token.incrementAndGet();
        int sourceRevision = code.hashCode();

        try {
            VALIDATION_EXECUTOR.submit(() -> {
            int line = 0;
            String message = "";
            try (Context context = Context.newBuilder("python")
                    .option("engine.WarnInterpreterOnly", "false")
                    .build()) {
                context.parse(Source.newBuilder("python", code, file).buildLiteral());
            } catch (PolyglotException exception) {
                line = sourceLine(exception);
                message = shortDiagnostic(exception.getMessage());
            } catch (Throwable throwable) {
                line = 1;
                message = shortDiagnostic(throwable.getMessage() == null
                        ? throwable.getClass().getSimpleName() : throwable.getMessage());
            }

            final int resultLine = line;
            final String resultMessage = message;
            level.getServer().execute(() -> {
                if (player.isRemoved() || robot.isRemoved() || token.get() != validationToken) return;
                net.minecraft.core.BlockPos computerPos = robot.getLinkedComputerPos();
                if (computerPos == null || !level.hasChunkAt(computerPos) ||
                        !(level.getBlockEntity(computerPos) instanceof ComputerBlockEntity)) return;
                dev.silverwall.programmablerobot.network.RobotNetworking.sendDiagnostic(
                        player, computerPos,
                        dev.silverwall.programmablerobot.network.RobotNetworking.virtualPath(robot, file),
                        resultLine, resultMessage, sourceRevision);
            });
            });
        } catch (RejectedExecutionException exception) {
            level.getServer().execute(() -> {
                if (player.isRemoved() || robot.isRemoved()) return;
                net.minecraft.core.BlockPos computerPos = robot.getLinkedComputerPos();
                if (computerPos == null || !level.hasChunkAt(computerPos) ||
                        !(level.getBlockEntity(computerPos) instanceof ComputerBlockEntity)) return;
                dev.silverwall.programmablerobot.network.RobotNetworking.sendDiagnostic(
                        player, computerPos,
                        dev.silverwall.programmablerobot.network.RobotNetworking.virtualPath(robot, file),
                        0, "Runtime queue is full; syntax validation was skipped; save again to retry.",
                        sourceRevision);
            });
        }
    }

    public static void start(RobotEntity robot) {
        tryStart(robot);
    }

    /**
     * Runs transient source (for example, Python generated from a .rflow graph)
     * through the same isolated, throttled runtime without modifying main.py.
     */
    public static void start(RobotEntity robot, String programSource) {
        tryStart(robot, programSource);
    }

    /** Compatibility wrapper for callers that do not need admission status. */
    public static void start(RobotEntity robot, String programSource,
                             Map<Integer, String> flowSourceMap, String flowFile) {
        tryStart(robot, programSource, flowSourceMap, flowFile);
    }

    public static boolean tryStart(RobotEntity robot) {
        return robot != null && tryStart(robot, robot.getMainPy(), null, null);
    }

    public static boolean tryStart(RobotEntity robot, String programSource) {
        return tryStart(robot, programSource, null, null);
    }

    public static boolean tryStart(RobotEntity robot, String programSource,
                                   Map<Integer, String> flowSourceMap, String flowFile) {
        return tryStart(robot, programSource, flowSourceMap, flowFile, Set.of(), null);
    }

    public static boolean tryStart(RobotEntity robot, String programSource,
                                   Map<Integer, String> flowSourceMap, String flowFile,
                                   Set<String> breakpoints, UUID ownerPlayerId) {
        return tryStart(robot, programSource, flowSourceMap, flowFile,
                breakpoints, ownerPlayerId, null);
    }

    /** Fleet overload binds the runtime process to the exact lease task identity. */
    public static boolean tryStart(RobotEntity robot, String programSource,
                                   Map<Integer, String> flowSourceMap, String flowFile,
                                   Set<String> breakpoints, UUID ownerPlayerId, UUID fleetTaskId) {
        if (robot == null || !(robot.level() instanceof ServerLevel serverLevel) ||
                programSource == null || programSource.length() > 32_768) return false;

        UUID id = robot.getUUID();
        RunState state = new RunState(robot, ownerPlayerId, flowFile, fleetTaskId);
        if (RUNS.putIfAbsent(id, state) != null) return false;
        if (!robot.tryBeginProgram()) {
            RUNS.remove(id, state);
            return false;
        }

        FlowTraceBridge flowTrace = flowSourceMap == null || flowSourceMap.isEmpty()
                ? null : new FlowTraceBridge(robot, serverLevel, flowFile, flowSourceMap, breakpoints);
        state.flowTrace = flowTrace;

        Future<?> submitted;
        try {
            submitted = EXECUTOR.submit(() -> {
            state.startedAtNanos = System.nanoTime();
            if (flowTrace != null) flowTrace.started();
            serverLevel.getServer().execute(() -> {
                if (!robot.isRemoved() && RUNS.get(id) == state) {
                    robot.setRuntimeMessage("RUNNING");
                }
            });
            Context context = null;
            RobotConsoleOutput stdout = new RobotConsoleOutput(robot, serverLevel, false);
            RobotConsoleOutput stderr = new RobotConsoleOutput(robot, serverLevel, true);
            try {
                context = Context.newBuilder("python")
                        .allowHostAccess(HostAccess.EXPLICIT)
                        .allowHostClassLookup(className -> false)
                        .allowIO(false)
                        .allowNativeAccess(false)
                        .allowCreateThread(false)
                        .option("engine.WarnInterpreterOnly", "false")
                        .out(stdout)
                        .err(stderr)
                        .build();

                state.context = context;
                if (state.cancelled) return;

                RobotApi api = new RobotApi(robot, serverLevel);
                Value bindings = context.getBindings("python");
                bindings.putMember("robot", api);
                bindings.putMember("_robot_line_delay_enabled", RobotExecutionConfig.isEnabled());
                bindings.putMember("_robot_flow_max_iterations", RobotExecutionConfig.maxFlowLoopIterations());
                bindings.putMember("_robot_flow_trace_enabled", flowTrace != null);
                bindings.putMember("_robot_flow_trace", flowTrace == null ? "" : flowTrace);
                context.eval("python", PRELUDE);
                context.eval(Source.newBuilder("python", programSource, "main.py").buildLiteral());
                stdout.flush();
                stderr.flush();

                if (!state.cancelled) {
                    robot.playTaskCompleted();
                    if (flowTrace != null) flowTrace.finished();
                    serverLevel.getServer().execute(() -> {
                        if (!robot.isRemoved()) robot.setRuntimeMessage("FINISHED");
                    });
                }
            } catch (PolyglotException exception) {
                if (!state.cancelled) {
                    String message = exception.getMessage() == null
                            ? "Python runtime error" : exception.getMessage();
                    message = message.replace('\r', ' ').replace('\n', ' ');
                    String safe = message.substring(0, Math.min(message.length(), 4_000));
                    int line = sourceLine(exception);
                    String file = sourceFile(exception);
                    String shortMessage = shortDiagnostic(message);
                    if (flowTrace != null) {
                        flowTrace.failed(line, shortMessage, FlowDiagnosticAdvisor.suggestion(shortMessage));
                    }
                    recordLog(robot, serverLevel, "ERROR",
                            "line " + line + " " + shortMessage + " | " + safe);
                    robot.playTaskError();
                    serverLevel.getServer().execute(() -> {
                        if (!robot.isRemoved()) {
                            robot.setRuntimeMessage("ERROR LINE " + line + ": " + shortMessage);
                            notifyRuntimeDiagnostic(robot, serverLevel, file, line, shortMessage);
                        }
                    });
                }
            } catch (Throwable throwable) {
                if (!state.cancelled) {
                    String message = throwable.getMessage() == null
                            ? throwable.getClass().getSimpleName() : throwable.getMessage();
                    String safe = message.substring(0, Math.min(message.length(), 4_000));
                    String shortMessage = shortDiagnostic(message);
                    if (flowTrace != null) {
                        flowTrace.failed(1, shortMessage, FlowDiagnosticAdvisor.suggestion(shortMessage));
                    }
                    recordLog(robot, serverLevel, "ERROR", safe);
                    robot.playTaskError();
                    serverLevel.getServer().execute(() -> {
                        if (!robot.isRemoved()) robot.setRuntimeMessage("ERROR: " +
                                safe.substring(0, Math.min(safe.length(), 220)));
                    });
                }
            } finally {
                state.context = null;
                if (context != null) {
                    try {
                        context.close();
                    } catch (Exception ignored) {
                    }
                }
                RUNS.remove(id, state);
                serverLevel.getServer().execute(() -> {
                    if (!robot.isRemoved()) {
                        robot.cancelRobotAction();
                        robot.setRunning(false);
                    }
                });
            }
            });
            state.future = submitted;
        } catch (RejectedExecutionException exception) {
            RUNS.remove(id, state);
            robot.setRunning(false);
            robot.setRuntimeMessage("RUNTIME QUEUE FULL");
            robot.appendLog("[SCHEDULER] Runtime queue is full; program was not admitted.");
            return false;
        }

        if (EXECUTOR.getQueue().contains(submitted)) {
            robot.setRuntimeMessage("QUEUED FOR RUNTIME");
            robot.appendLog("[SCHEDULER] Program queued while runtime workers are busy.");
        }
        return true;
    }

    /** True only while the exact Fleet owner/task pair still owns this robot's runtime process. */
    public static boolean isFleetTaskActive(RobotEntity robot, UUID ownerId, UUID taskId) {
        if (robot == null || ownerId == null || taskId == null) return false;
        RunState state = RUNS.get(robot.getUUID());
        return state != null && !state.cancelled
                && ownerId.equals(state.ownerPlayerId)
                && taskId.equals(state.fleetTaskId);
    }

    /** Runtime worker and bounded-queue statistics for the RobOS Task Manager. */
    public record SchedulerSnapshot(int activeWorkers, int workerCapacity,
                                    int queuedRuns, int queueCapacity) {}

    /** Per-robot process information. Queue position is one-based, or zero when not queued. */
    public record ProcessSnapshot(String state, String programFile, long elapsedMillis,
                                  int queuePosition, String activeNodeId) {}

    public static SchedulerSnapshot schedulerSnapshot() {
        return new SchedulerSnapshot(
                EXECUTOR.getActiveCount(),
                RobotRuntimeScheduler.WORKER_COUNT,
                EXECUTOR.getQueue().size(),
                RobotRuntimeScheduler.QUEUE_CAPACITY
        );
    }

    public static ProcessSnapshot processSnapshot(RobotEntity robot) {
        if (robot == null) return new ProcessSnapshot("UNKNOWN", "", 0L, 0, "");
        return processSnapshot(robot, RUNS.get(robot.getUUID()));
    }

    /** Returns an empty snapshot unless the active process belongs to the supplied owner. */
    public static ProcessSnapshot processSnapshot(RobotEntity robot, UUID ownerId) {
        if (robot == null || ownerId == null) return new ProcessSnapshot("", "", 0L, 0, "");
        RunState state = RUNS.get(robot.getUUID());
        if (state == null || !ownerId.equals(state.ownerPlayerId)) {
            return new ProcessSnapshot("", "", 0L, 0, "");
        }
        return processSnapshot(robot, state);
    }

    private static ProcessSnapshot processSnapshot(RobotEntity robot, RunState state) {
        if (state == null) return new ProcessSnapshot("", "", 0L, 0, "");
        if (RUNS.get(robot.getUUID()) != state) return new ProcessSnapshot("", "", 0L, 0, "");

        int queueIndex = -1;
        Future<?> submitted = state.future;
        if (submitted instanceof Runnable runnable) {
            int currentIndex = 0;
            for (Runnable queued : EXECUTOR.getQueue()) {
                if (queued == runnable) {
                    queueIndex = currentIndex;
                    break;
                }
                currentIndex++;
            }
        }
        boolean queued = queueIndex >= 0;
        long startedAt = state.startedAtNanos;
        long elapsed = startedAt <= 0L ? 0L
                : TimeUnit.NANOSECONDS.toMillis(Math.max(0L, System.nanoTime() - startedAt));
        String processState;
        if (queued) {
            processState = "QUEUED";
        } else if (startedAt <= 0L) {
            processState = "STARTING";
        } else if (state.flowTrace != null) {
            processState = state.flowTrace.currentState();
        } else {
            processState = "RUNNING";
        }
        String node = state.flowTrace == null ? "" : state.flowTrace.currentNodeId();
        return new ProcessSnapshot(processState, state.programFile, elapsed,
                queued ? queueIndex + 1 : 0, node);
    }

    public static boolean pauseFlow(RobotEntity robot, String flowFile) {
        FlowTraceBridge bridge = flowBridge(robot, flowFile);
        return bridge != null && bridge.pause();
    }

    public static boolean resumeFlow(RobotEntity robot, String flowFile) {
        FlowTraceBridge bridge = flowBridge(robot, flowFile);
        return bridge != null && bridge.resume();
    }

    public static boolean stepFlow(RobotEntity robot, String flowFile) {
        FlowTraceBridge bridge = flowBridge(robot, flowFile);
        return bridge != null && bridge.step();
    }

    private static FlowTraceBridge flowBridge(RobotEntity robot, String flowFile) {
        if (robot == null) return null;
        RunState state = RUNS.get(robot.getUUID());
        if (state == null || state.cancelled || state.flowTrace == null
                || !state.flowTrace.matches(flowFile)) return null;
        return state.flowTrace;
    }

    /** Releases every active or paused context when the Minecraft server is stopping. */
    public static void stopAll() {
        for (RunState state : RUNS.values().toArray(RunState[]::new)) {
            if (state.robot != null) stop(state.robot);
        }
    }

    /** Disconnect cleanup is scoped to programs explicitly started by that player. */
    public static void stopRunsOwnedBy(UUID playerId) {
        if (playerId == null) return;
        for (RunState state : RUNS.values().toArray(RunState[]::new)) {
            if (playerId.equals(state.ownerPlayerId) && state.robot != null) stop(state.robot);
        }
    }

    /** Stops only a run started under the same external principal identity. */
    public static boolean stopIfOwnedBy(RobotEntity robot, UUID ownerId) {
        if (robot == null || ownerId == null) return false;
        RunState state = RUNS.get(robot.getUUID());
        if (state == null || !ownerId.equals(state.ownerPlayerId)) return false;
        stop(robot);
        return true;
    }

    public static void stop(RobotEntity robot) {
        RunState state = RUNS.remove(robot.getUUID());
        robot.cancelRobotAction();
        if (state != null) {
            state.cancelled = true;
            Future<?> submitted = state.future;
            if (submitted instanceof Runnable runnable && EXECUTOR.getQueue().remove(runnable)) {
                submitted.cancel(false);
            }
            if (state.flowTrace != null) state.flowTrace.stopped();
            Context context = state.context;
            if (context != null) {
                try {
                    context.close(true);
                } catch (Exception ignored) {
                }
            }
        }
        robot.setRunning(false);
        robot.setRuntimeMessage("STOPPED");
    }

    private static int sourceLine(PolyglotException exception) {
        try {
            SourceSection section = exception.getSourceLocation();
            return section != null && section.isAvailable() ? Math.max(1, section.getStartLine()) : 1;
        } catch (RuntimeException ignored) {
            return 1;
        }
    }

    private static String sourceFile(PolyglotException exception) {
        try {
            SourceSection section = exception.getSourceLocation();
            if (section != null && section.isAvailable()) {
                String name = section.getSource().getName();
                if (name != null && name.startsWith("robot://")) {
                    name = name.substring("robot://".length());
                }
                if (name != null && name.endsWith(".py")) return name;
            }
        } catch (RuntimeException ignored) {
        }
        return "main.py";
    }

    private static String shortDiagnostic(String message) {
        if (message == null || message.isBlank()) return "Python error";
        String first = message.replace('\r', ' ').split("\\n", 2)[0].strip();
        int colon = first.indexOf(": ");
        if (colon >= 0 && (first.startsWith("SyntaxError") || first.startsWith("NameError") ||
                first.startsWith("TypeError") || first.startsWith("IndentationError"))) {
            first = first.substring(colon + 2);
        }
        return first.substring(0, Math.min(first.length(), 220));
    }

    private static void notifyRuntimeDiagnostic(RobotEntity robot, ServerLevel level,
                                                String file, int line, String message) {
        net.minecraft.core.BlockPos pos = robot.getLinkedComputerPos();
        if (pos == null || !level.hasChunkAt(pos) ||
                !(level.getBlockEntity(pos) instanceof ComputerBlockEntity)) return;
        String source = robot.getProgramFile(file);
        if (source == null) {
            file = "main.py";
            source = robot.getMainPy();
        }
        dev.silverwall.programmablerobot.network.RobotNetworking.broadcastDiagnostic(
                level, pos, dev.silverwall.programmablerobot.network.RobotNetworking.virtualPath(robot, file),
                line, message, source.hashCode());
    }

    private static void recordLog(RobotEntity robot, ServerLevel level, String type, String message) {
        level.getServer().execute(() -> {
            if (robot.isRemoved()) return;
            robot.appendLog("[" + type + "] " + message);
        });
    }

    private static void broadcast(RobotEntity robot, ServerLevel level, String line, boolean stderr) {
        level.getServer().execute(() -> {
            if (robot.isRemoved()) return;
            String type = stderr ? "STDERR" : "PRINT";
            robot.appendLog("[" + type + "] " + line);
        });
    }

    private static final class RobotConsoleOutput extends OutputStream {
        private final RobotEntity robot;
        private final ServerLevel level;
        private final boolean stderr;
        private final ByteArrayOutputStream line = new ByteArrayOutputStream();

        private RobotConsoleOutput(RobotEntity robot, ServerLevel level, boolean stderr) {
            this.robot = robot;
            this.level = level;
            this.stderr = stderr;
        }

        @Override
        public synchronized void write(int value) {
            if (value == '\n') {
                emit();
            } else if (value != '\r' && line.size() < 2_000) {
                line.write(value);
            }
        }

        @Override
        public synchronized void write(byte[] bytes, int offset, int length) {
            for (int i = offset; i < offset + length; i++) write(bytes[i]);
        }

        @Override
        public synchronized void flush() {
            if (line.size() > 0) emit();
        }

        private void emit() {
            String message = new String(line.toByteArray(), StandardCharsets.UTF_8);
            line.reset();
            if (!message.isBlank()) broadcast(robot, level, message, stderr);
        }
    }

    public static final class FlowTraceBridge {
        private final RobotEntity robot;
        private final ServerLevel level;
        private final String flowFile;
        private final FlowTraceTracker tracker;
        private final FlowDebugSession debug;
        private long lastTransitionAtNanos;
        private volatile String currentState = "STARTING";

        private FlowTraceBridge(RobotEntity robot, ServerLevel level,
                                String flowFile, Map<Integer, String> sourceMap, Set<String> breakpoints) {
            this.robot = robot;
            this.level = level;
            this.flowFile = flowFile == null ? "" : flowFile;
            this.tracker = new FlowTraceTracker(sourceMap);
            this.debug = new FlowDebugSession(breakpoints);
        }

        @HostAccess.Export
        public void onLine(int oneBasedLine, String localsJson) {
            tracker.onLine(oneBasedLine).ifPresent(transition -> {
                Map<String, String> watches = snapshotLocals(localsJson);
                boolean pause = debug.enterNode(transition.activeNodeId(), transition.line(), watches);
                if (pause) {
                    publish("PAUSED", transition.activeNodeId(), transition.previousNodeId(),
                            transition.line(), "Paused before entering breakpoint/node.", "");
                    if (!debug.awaitResume()) return;
                    publish("RUNNING", transition.activeNodeId(), transition.previousNodeId(),
                            transition.line(), "Execution resumed.", "");
                    return;
                }

                long now = System.nanoTime();
                synchronized (this) {
                    // UI frames cannot display thousands of transitions per second.
                    if (now - lastTransitionAtNanos < 33_000_000L) return;
                    lastTransitionAtNanos = now;
                }
                publish("RUNNING", transition.activeNodeId(), transition.previousNodeId(),
                        transition.line(), "", "");
            });
        }

        private static Map<String, String> snapshotLocals(String localsJson) {
            if (localsJson == null || localsJson.isBlank() || localsJson.length() > 4_096) return Map.of();
            Map<String, String> snapshot = new LinkedHashMap<>();
            try {
                JsonElement parsed = JsonParser.parseString(localsJson);
                if (!parsed.isJsonObject()) return Map.of();
                JsonObject values = parsed.getAsJsonObject();
                for (Map.Entry<String, JsonElement> entry : values.entrySet()) {
                    String name = entry.getKey();
                    JsonElement value = entry.getValue();
                    if (name == null || name.isBlank() || name.length() > 32
                            || value == null || !value.isJsonPrimitive()
                            || !value.getAsJsonPrimitive().isString()) continue;
                    String rendered = value.getAsString();
                    snapshot.put(name, rendered.substring(0, Math.min(96, rendered.length())));
                    if (snapshot.size() >= FlowDebugSession.MAX_WATCHES) break;
                }
            } catch (RuntimeException ignored) {
                return Map.of();
            }
            return snapshot;
        }

        private void started() {
            publish("RUNNING", "", "", 0, "", "");
        }

        private void failed(int line, String message, String suggestion) {
            FlowTraceTracker.Transition transition = tracker.onFailure(line);
            debug.finish("FAILED");
            publish("FAILED", transition.activeNodeId(), transition.previousNodeId(),
                    transition.line(), message, suggestion);
        }

        private void finished() {
            debug.finish("FINISHED");
            publish("FINISHED", "", tracker.activeNodeId(), 0, "", "");
        }

        private void stopped() {
            debug.stop();
            publish("STOPPED", "", tracker.activeNodeId(), 0, "", "");
        }

        private boolean pause() {
            if (!debug.requestPause()) return false;
            publish("PAUSE PENDING", debug.activeNodeId(), "", 0, "Pause requested at the next node.", "");
            return true;
        }

        private boolean resume() {
            if (!debug.resume()) return false;
            publish("RUNNING", debug.activeNodeId(), "", 0, "Execution resumed.", "");
            return true;
        }

        private boolean step() {
            if (!debug.step()) return false;
            publish("STEPPING", debug.activeNodeId(), "", 0, "Running one node.", "");
            return true;
        }

        private boolean matches(String requestedFile) {
            return requestedFile != null && flowFile.equals(requestedFile);
        }

        private String currentState() {
            return currentState;
        }

        private String currentNodeId() {
            String active = tracker.activeNodeId();
            return active == null ? "" : active;
        }

        private void publish(String state, String activeNode, String previousNode,
                             int line, String message, String suggestion) {
            currentState = state == null ? "RUNNING" : state;
            if (level.getServer() == null) return;
            String breakpointData = debug.breakpointsText();
            String watchData = debug.watchText();
            String historyData = debug.historyText();
            level.getServer().execute(() -> {
                if (robot.isRemoved()) return;
                dev.silverwall.programmablerobot.network.RobotNetworking.broadcastFlowTrace(
                        level, robot, flowFile, activeNode, previousNode, state, line, message, suggestion,
                        breakpointData, watchData, historyData);
            });
        }
    }

    private static final class RunState {
        private final RobotEntity robot;
        private final UUID ownerPlayerId;
        private final UUID fleetTaskId;
        private final String programFile;
        private volatile Context context;
        private volatile Future<?> future;
        private volatile long startedAtNanos;
        private volatile boolean cancelled;
        private volatile FlowTraceBridge flowTrace;

        private RunState(RobotEntity robot, UUID ownerPlayerId, String programFile, UUID fleetTaskId) {
            this.robot = robot;
            this.ownerPlayerId = ownerPlayerId;
            this.programFile = programFile == null || programFile.isBlank() ? "main.py" : programFile;
            this.fleetTaskId = fleetTaskId;
        }
    }}
