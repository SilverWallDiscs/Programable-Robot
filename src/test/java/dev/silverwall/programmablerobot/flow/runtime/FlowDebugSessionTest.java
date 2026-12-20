package dev.silverwall.programmablerobot.flow.runtime;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class FlowDebugSessionTest {
    @Test
    void breakpointPausesWorkerUntilResume() throws Exception {
        FlowDebugSession session = new FlowDebugSession(java.util.Set.of("node_b"));
        assertFalse(session.enterNode("node_a", 1, Map.of("count", "int:1")));
        assertTrue(session.enterNode("node_b", 2, Map.of("count", "int:2")));
        assertTrue(session.isPaused());

        CountDownLatch resumed = new CountDownLatch(1);
        Thread worker = new Thread(() -> {
            if (session.awaitResume()) resumed.countDown();
        });
        worker.start();
        assertTrue(session.resume());
        assertTrue(resumed.await(1, TimeUnit.SECONDS));
        worker.join(1_000);
        assertFalse(worker.isAlive());
    }

    @Test
    void stepRunsUntilTheNextNodeBoundary() {
        FlowDebugSession session = new FlowDebugSession(java.util.Set.of());
        assertFalse(session.enterNode("node_a", 1, Map.of()));
        assertTrue(session.requestPause());
        assertTrue(session.enterNode("node_b", 2, Map.of()));
        assertTrue(session.isPaused());

        assertTrue(session.step());
        assertFalse(session.isPaused());
        assertTrue(session.enterNode("node_c", 3, Map.of()));
        assertTrue(session.isPaused());
        assertEquals("node_c", session.activeNodeId());
    }

    @Test
    void stopReleasesAWorkerWaitingAtBreakpoint() throws Exception {
        FlowDebugSession session = new FlowDebugSession(java.util.Set.of("node_a"));
        assertTrue(session.enterNode("node_a", 1, Map.of()));
        CountDownLatch finished = new CountDownLatch(1);
        Thread worker = new Thread(() -> {
            session.awaitResume();
            finished.countDown();
        });
        worker.start();
        session.stop();
        assertTrue(finished.await(1, TimeUnit.SECONDS));
        worker.join(1_000);
        assertFalse(worker.isAlive());
        assertEquals("STOPPED", session.state());
    }

    @Test
    void historyAndWatchesAreBoundedAndSensitiveValuesRedacted() {
        FlowDebugSession session = new FlowDebugSession(java.util.Set.of());
        for (int i = 0; i < 50; i++) {
            session.enterNode("node_" + i, i + 1, Map.of(
                    "count", "int:" + i,
                    "api_token", "secret-value",
                    "_internal", "private"
            ));
        }
        assertEquals(FlowDebugSession.MAX_HISTORY, session.historyText().split("\\R").length);
        assertTrue(session.watchText().contains("count|int:49"));
        assertFalse(session.watchText().contains("secret-value"));
        assertFalse(session.watchText().contains("_internal"));
    }
}
