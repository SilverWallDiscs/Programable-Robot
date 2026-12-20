package dev.silverwall.programmablerobot.mcp;

/** A fixed-window request limiter. The endpoint is loopback-only and uses one token. */
final class RobosMcpRequestLimiter {
    private static final long WINDOW_NANOS = 60_000_000_000L;

    private final int limit;
    private long windowStartedAt;
    private int requests;

    RobosMcpRequestLimiter(int limit) {
        this.limit = Math.max(1, limit);
    }

    synchronized boolean tryAcquire() {
        return tryAcquire(System.nanoTime());
    }

    synchronized boolean tryAcquire(long nowNanos) {
        if (windowStartedAt == 0L || nowNanos - windowStartedAt >= WINDOW_NANOS || nowNanos < windowStartedAt) {
            windowStartedAt = nowNanos == 0L ? 1L : nowNanos;
            requests = 0;
        }
        if (requests >= limit) return false;
        requests++;
        return true;
    }
}
