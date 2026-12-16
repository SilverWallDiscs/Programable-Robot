package dev.silverwall.programmablerobot.python;

import dev.silverwall.programmablerobot.entity.RobotEntity;
import net.minecraft.server.level.ServerLevel;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.Value;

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
            move = robot.move
            look = robot.look
            break_block = robot.break_block
            mine = robot.break_block
            use = robot.use
            surround = lambda: dict(robot.surround())
            jump = robot.jump
            inv = lambda: list(robot.inv())
            coords = lambda: dict(robot.coords())
            drop = robot.drop
            equip = robot.equip
            transfer = robot.transfer
            sleep = robot.sleep
            log = robot.log
            """;

    private RobotPythonRuntime() {}

    public static void start(RobotEntity robot) {
        if (!(robot.level() instanceof ServerLevel serverLevel)) {
            return;
        }

        UUID id = robot.getUUID();
        RunState state = new RunState();
        if (RUNS.putIfAbsent(id, state) != null) {
            return;
        }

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
                        .build();

                state.context = context;
                if (state.cancelled) {
                    return;
                }

                RobotApi api = new RobotApi(robot, serverLevel);
                Value bindings = context.getBindings("python");
                bindings.putMember("robot", api);
                context.eval("python", PRELUDE);
                context.eval("python", robot.getMainPy());

                if (!state.cancelled) {
                    serverLevel.getServer().execute(() -> {
                        if (!robot.isRemoved()) {
                            robot.setRuntimeMessage("FINISHED");
                        }
                    });
                }
            } catch (PolyglotException exception) {
                if (!state.cancelled) {
                    String message = exception.getMessage() == null ? "Python runtime error" : exception.getMessage();
                    message = message.replace('\n', ' ');
                    String finalMessage = message.substring(0, Math.min(message.length(), 220));
                    serverLevel.getServer().execute(() -> {
                        if (!robot.isRemoved()) {
                            robot.setRuntimeMessage("ERROR: " + finalMessage);
                        }
                    });
                }
            } catch (Throwable throwable) {
                if (!state.cancelled) {
                    String message = throwable.getMessage() == null ? throwable.getClass().getSimpleName() : throwable.getMessage();
                    String finalMessage = message.substring(0, Math.min(message.length(), 220));
                    serverLevel.getServer().execute(() -> {
                        if (!robot.isRemoved()) {
                            robot.setRuntimeMessage("ERROR: " + finalMessage);
                        }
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
        robot.setRunning(false);
        robot.setRuntimeMessage("STOPPED");
    }

    private static final class RunState {
        private volatile Context context;
        private volatile boolean cancelled;
    }
}
