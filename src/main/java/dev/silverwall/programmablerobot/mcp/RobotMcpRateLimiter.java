package dev.silverwall.programmablerobot.mcp;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Bounded per-principal rolling-window limiter. Access is synchronized for HTTP worker threads. */
public final class RobotMcpRateLimiter {
    private static final long WINDOW_MILLIS = 60_000L;
    private static final int MAX_TRACKED_PRINCIPALS = 256;
    private final Map<String, ArrayDeque<Long>> requests = new HashMap<>();
    private final int maximumPerMinute;

    public RobotMcpRateLimiter(int maximumPerMinute) {
        this.maximumPerMinute = Math.max(1, Math.min(600, maximumPerMinute));
    }

    public synchronized boolean tryAcquire(String principalId, long nowMillis) {
        if (principalId == null || principalId.isBlank()) return false;
        ArrayDeque<Long> bucket = requests.get(principalId);
        if (bucket == null) {
            if (requests.size() >= MAX_TRACKED_PRINCIPALS) {
                Iterator<String> iterator = requests.keySet().iterator();
                if (iterator.hasNext()) requests.remove(iterator.next());
            }
            bucket = new ArrayDeque<>();
            requests.put(principalId, bucket);
        }

        while (!bucket.isEmpty() && nowMillis - bucket.peekFirst() >= WINDOW_MILLIS) {
            bucket.removeFirst();
        }
        if (bucket.size() >= maximumPerMinute) return false;
        bucket.addLast(nowMillis);
        return true;
    }

    public synchronized int trackedPrincipals() {
        return requests.size();
    }
}
