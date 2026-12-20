package dev.silverwall.programmablerobot.mcp;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Bounded in-memory handles for long-running MCP workflow requests. */
public final class RobotMcpRunHandleRegistry {
    public static final int MAX_HANDLES = 128;
    public static final long RETENTION_MILLIS = 6L * 60L * 60L * 1000L;

    public record Handle(UUID id, UUID robotId, UUID principalOwnerId, String programPath, long createdAtMillis) { }

    private final LinkedHashMap<UUID, Handle> handles = new LinkedHashMap<>();

    public synchronized Handle register(UUID robotId, UUID ownerId, String programPath, long nowMillis) {
        if (robotId == null || ownerId == null || programPath == null || programPath.isBlank()
                || programPath.length() > 512) {
            throw new IllegalArgumentException("A valid robot, owner and program path are required.");
        }
        prune(nowMillis);
        while (handles.size() >= MAX_HANDLES) {
            Iterator<UUID> iterator = handles.keySet().iterator();
            if (!iterator.hasNext()) break;
            handles.remove(iterator.next());
        }
        Handle handle = new Handle(UUID.randomUUID(), robotId, ownerId, programPath, nowMillis);
        handles.put(handle.id(), handle);
        return handle;
    }

    /** Unknown, expired and other-principal handles are intentionally indistinguishable. */
    public synchronized Handle find(UUID handleId, UUID ownerId, long nowMillis) {
        prune(nowMillis);
        if (handleId == null || ownerId == null) return null;
        Handle handle = handles.get(handleId);
        return handle != null && handle.principalOwnerId().equals(ownerId) ? handle : null;
    }

    public synchronized int size(long nowMillis) {
        prune(nowMillis);
        return handles.size();
    }

    private void prune(long nowMillis) {
        Iterator<Map.Entry<UUID, Handle>> iterator = handles.entrySet().iterator();
        while (iterator.hasNext()) {
            Handle handle = iterator.next().getValue();
            if (nowMillis - handle.createdAtMillis() >= RETENTION_MILLIS || nowMillis < handle.createdAtMillis()) {
                iterator.remove();
            }
        }
    }
}
