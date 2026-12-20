package dev.silverwall.programmablerobot.python;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RobotRuntimeSchedulerTest {

    @Test
    void syntaxValidationHasSeparateBoundedCapacity() {
        ThreadPoolExecutor runtime = RobotRuntimeScheduler.create();
        ThreadPoolExecutor validation = RobotRuntimeScheduler.createValidationExecutor();
        try {
            assertNotSame(runtime, validation);
            assertEquals(RobotRuntimeScheduler.WORKER_COUNT, runtime.getCorePoolSize());
            assertEquals(RobotRuntimeScheduler.QUEUE_CAPACITY, runtime.getQueue().remainingCapacity());
            assertEquals(RobotRuntimeScheduler.VALIDATION_WORKER_COUNT, validation.getCorePoolSize());
            assertEquals(RobotRuntimeScheduler.VALIDATION_QUEUE_CAPACITY,
                    validation.getQueue().remainingCapacity());
        } finally {
            runtime.shutdownNow();
            validation.shutdownNow();
        }
    }

    @Test
    void runtimeQueueIsBoundedBehindTwoWorkers() throws Exception {
        ThreadPoolExecutor executor = RobotRuntimeScheduler.create();
        CountDownLatch workersStarted = new CountDownLatch(RobotRuntimeScheduler.WORKER_COUNT);
        CountDownLatch releaseWorkers = new CountDownLatch(1);

        try {
            Runnable blocker = () -> {
                workersStarted.countDown();
                try {
                    releaseWorkers.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            };

            executor.execute(blocker);
            executor.execute(blocker);
            assertTrue(workersStarted.await(5, TimeUnit.SECONDS));

            for (int i = 0; i < RobotRuntimeScheduler.QUEUE_CAPACITY; i++) {
                executor.execute(() -> {});
            }

            assertEquals(RobotRuntimeScheduler.WORKER_COUNT, executor.getActiveCount());
            assertEquals(RobotRuntimeScheduler.QUEUE_CAPACITY, executor.getQueue().size());
            assertThrows(RejectedExecutionException.class, () -> executor.execute(() -> {}));
        } finally {
            releaseWorkers.countDown();
            executor.shutdown();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }
    }
}
