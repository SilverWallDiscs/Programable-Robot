package dev.silverwall.programmablerobot.python;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.block.ComputerBlockEntity;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.Value;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RobotPythonRuntime {
    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "ProgrammableRobot-Python");
        thread.setDaemon(true);
        return thread;
    });
    private static final ConcurrentHashMap<UUID, RunState> RUNS = new ConcurrentHashMap<>();

    private static final String PRELUDE = """
            import json as _json
            import sys as _sys
            import importlib.abc as _abc
            import importlib.util as _util

            move = robot.move
            look = robot.look
            looking = robot.looking
            hit = robot.hit
            break_block = robot.break_block
            mine = robot.break_block
            use = robot.use
            fix_position = robot.fix_position
            place_block = robot.place_block
            surround = lambda: _json.loads(robot.surroundJson())
            jump = robot.jump
            inv = lambda: _json.loads(robot.invJson())
            coords = lambda: _json.loads(robot.coordsJson())
            drop = robot.drop
            equip = robot.equip
            transfer = robot.transfer
            sleep = robot.sleep
            log = robot.log
            name = robot.name
            say = robot.say

            class _RobotModuleLoader(_abc.Loader):
                def __init__(self, source):
                    self.source = source
                def create_module(self, spec):
                    return None
                def exec_module(self, module):
                    exec(compile(self.source, module.__spec__.origin, "exec"), module.__dict__)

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
            """;

    private RobotPythonRuntime() {}

    public static void start(RobotEntity robot) {
        if (!(robot.level() instanceof ServerLevel serverLevel)) return;

        UUID id = robot.getUUID();
        RunState state = new RunState();
        if (RUNS.putIfAbsent(id, state) != null) return;

        robot.setRunning(true);
        robot.setRuntimeMessage("RUNNING");

        EXECUTOR.submit(() -> {
            Context context = null;
            try {
                context = Context.newBuilder("python")
                        .allowHostAccess(HostAccess.EXPLICIT)
                        .allowHostClassLookup(className -> false)
                        .allowIO(false)
                        .allowNativeAccess(false)
                        .allowCreateThread(false)
                        .option("engine.WarnInterpreterOnly", "false")
                        .out(new RobotConsoleOutput(robot, serverLevel, false))
                        .err(new RobotConsoleOutput(robot, serverLevel, true))
                        .build();

                state.context = context;
                if (state.cancelled) return;

                RobotApi api = new RobotApi(robot, serverLevel);
                Value bindings = context.getBindings("python");
                bindings.putMember("robot", api);
                context.eval("python", PRELUDE);
                context.eval("python", robot.getMainPy());

                if (!state.cancelled) {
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
                    recordLog(robot, serverLevel, "ERROR", safe);
                    serverLevel.getServer().execute(() -> {
                        if (!robot.isRemoved()) robot.setRuntimeMessage("ERROR: " +
                                safe.substring(0, Math.min(safe.length(), 220)));
                    });
                }
            } catch (Throwable throwable) {
                if (!state.cancelled) {
                    String message = throwable.getMessage() == null
                            ? throwable.getClass().getSimpleName() : throwable.getMessage();
                    String safe = message.substring(0, Math.min(message.length(), 4_000));
                    recordLog(robot, serverLevel, "ERROR", safe);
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
    }

    public static void stop(RobotEntity robot) {
        RunState state = RUNS.remove(robot.getUUID());
        if (state != null) {
            state.cancelled = true;
            Context context = state.context;
            if (context != null) {
                try {
                    context.close(true);
                } catch (Exception ignored) {
                }
            }
        }
        robot.cancelRobotAction();
        robot.setRunning(false);
        robot.setRuntimeMessage("STOPPED");
    }

    private static void recordLog(RobotEntity robot, ServerLevel level, String type, String message) {
        level.getServer().execute(() -> {
            if (robot.isRemoved()) return;
            String line = "[" + type + "] " + message;
            robot.appendLog(line);
            ProgrammableRobot.LOGGER.info("[Robot {}] {}", robot.getUUID(), line);
            ComputerBlockEntity computer = linkedComputer(robot, level);
            if (computer != null) computer.appendLog(line);
        });
    }

    private static ComputerBlockEntity linkedComputer(RobotEntity robot, ServerLevel level) {
        if (robot.getLinkedComputerPos() == null || !level.hasChunkAt(robot.getLinkedComputerPos())) {
            return null;
        }
        if (level.getBlockEntity(robot.getLinkedComputerPos()) instanceof ComputerBlockEntity computer) {
            return computer;
        }
        return null;
    }

    private static void broadcast(RobotEntity robot, ServerLevel level, String line, boolean stderr) {
        level.getServer().execute(() -> {
            if (robot.isRemoved()) return;
            String type = stderr ? "STDERR" : "PRINT";
            robot.appendLog("[" + type + "] " + line);
            ComputerBlockEntity computer = linkedComputer(robot, level);
            if (computer != null) computer.appendLog("[" + type + "] " + line);
            if (!stderr) {
                String prefix = "[Robot " + robot.getRobotName() + "] ";
                level.getServer().getPlayerList().broadcastSystemMessage(
                        Component.literal(prefix + line), false);
            }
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

    private static final class RunState {
        private volatile Context context;
        private volatile boolean cancelled;
    }
}
