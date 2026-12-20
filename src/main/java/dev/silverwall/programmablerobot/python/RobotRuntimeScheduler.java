package dev.silverwall.programmablerobot.python;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Shared admission policy for isolated robot Python/Flow workers. */
public final class RobotRuntimeScheduler {
    public static final int WORKER_COUNT = 2;
    public static final int QUEUE_CAPACITY = 32;
    public static final int VALIDATION_WORKER_COUNT = 1;
    public static final int VALIDATION_QUEUE_CAPACITY = 16;

    private RobotRuntimeScheduler() {}

    public static ThreadPoolExecutor create() {
        return new ThreadPoolExecutor(
                WORKER_COUNT,
                WORKER_COUNT,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY),
                runnable -> daemonThread("ProgrammableRobot-Python", runnable),
                new ThreadPoolExecutor.AbortPolicy()
        );
    }

    /** Syntax checks have separate capacity and never consume robot execution slots. */
    public static ThreadPoolExecutor createValidationExecutor() {
        return new ThreadPoolExecutor(
                VALIDATION_WORKER_COUNT,
                VALIDATION_WORKER_COUNT,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(VALIDATION_QUEUE_CAPACITY),
                runnable -> daemonThread("ProgrammableRobot-Python-Validation", runnable),
                new ThreadPoolExecutor.AbortPolicy()
        );
    }

    private static Thread daemonThread(String name, Runnable runnable) {
        Thread thread = new Thread(runnable, name);
        thread.setDaemon(true);
        return thread;
    }
}
