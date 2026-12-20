package dev.silverwall.programmablerobot.python;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Shared admission policy for isolated robot Python/Flow workers. */
public final class RobotRuntimeScheduler {
    public static final int WORKER_COUNT = 2;
    public static final int QUEUE_CAPACITY = 32;

    private RobotRuntimeScheduler() {}

    public static ThreadPoolExecutor create() {
        return new ThreadPoolExecutor(
                WORKER_COUNT,
                WORKER_COUNT,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY),
                runnable -> {
                    Thread thread = new Thread(runnable, "ProgrammableRobot-Python");
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.AbortPolicy()
        );
    }
}
