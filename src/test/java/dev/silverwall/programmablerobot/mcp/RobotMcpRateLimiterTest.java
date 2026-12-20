package dev.silverwall.programmablerobot.mcp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RobotMcpRateLimiterTest {
    @Test
    void limitsEachPrincipalWithinARollingMinuteWindow() {
        RobotMcpRateLimiter limiter = new RobotMcpRateLimiter(2);

        assertTrue(limiter.tryAcquire("agent-a", 1_000));
        assertTrue(limiter.tryAcquire("agent-a", 1_500));
        assertFalse(limiter.tryAcquire("agent-a", 2_000));
        assertTrue(limiter.tryAcquire("agent-a", 61_000));
        assertTrue(limiter.tryAcquire("agent-b", 2_000));
    }

    @Test
    void rejectsBlankPrincipalAndBoundsTracking() {
        RobotMcpRateLimiter limiter = new RobotMcpRateLimiter(1);
        assertFalse(limiter.tryAcquire("", 0));
        for (int i = 0; i < 300; i++) {
            assertTrue(limiter.tryAcquire("principal-" + i, i));
        }
        assertTrue(limiter.trackedPrincipals() <= 256);
    }

    @Test
    void clampsConfiguredRequestLimit() {
        assertTrue(new RobotMcpRateLimiter(0).tryAcquire("one", 1));
        RobotMcpRateLimiter limiter = new RobotMcpRateLimiter(10_000);
        for (int i = 0; i < 600; i++) assertTrue(limiter.tryAcquire("one", i));
        assertFalse(limiter.tryAcquire("one", 601));
    }
}
