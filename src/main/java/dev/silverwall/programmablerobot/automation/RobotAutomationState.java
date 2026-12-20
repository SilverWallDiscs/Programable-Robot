package dev.silverwall.programmablerobot.automation;

import java.util.ArrayList;
import java.util.List;

/** Persisted trigger baselines, timers, cooldowns and bounded event queue. */
public final class RobotAutomationState {
    public static final int MAX_PENDING_EVENTS = 4;

    public long nextIntervalGameTime = -1L;
    public int scheduledIntervalSeconds = -1;
    public long nextSensorGameTime = -1L;
    public int scheduledSensorIntervalSeconds = -1;
    public String sensorConfiguration = "";

    public long nextAllowedRunGameTime;
    public long quotaWindowStartGameTime = -1L;
    public int runsInQuotaWindow;
    public boolean quotaNoticeLogged;
    public boolean queueOverflowLogged;

    public boolean initialized;
    public boolean lastRedstonePowered;
    public boolean lastBatteryLow;
    public int lastLowBatteryThreshold = -1;
    public boolean lastCharging;
    public boolean lastSensorDetected;
    public boolean sensorInitialized;

    public List<String> pendingEvents = new ArrayList<>();
    public String lastEvent = "";
    public String lastOutcome = "NEVER";
    public long lastRunGameTime = -1L;
    public boolean observedRunning;

    public synchronized boolean enqueue(String event) {
        if (event == null || event.isBlank()) return false;
        if (pendingEvents == null) pendingEvents = new ArrayList<>();
        if (pendingEvents.contains(event) || pendingEvents.size() >= MAX_PENDING_EVENTS) return false;
        pendingEvents.add(event);
        return true;
    }

    public synchronized boolean isQueueFull() {
        return pendingEvents != null && pendingEvents.size() >= MAX_PENDING_EVENTS;
    }

    public synchronized String pollEvent() {
        if (pendingEvents == null || pendingEvents.isEmpty()) return null;
        return pendingEvents.remove(0);
    }

    public synchronized boolean hasPendingEvents() {
        return pendingEvents != null && !pendingEvents.isEmpty();
    }

    public synchronized void clearPendingEvents() {
        if (pendingEvents != null) pendingEvents.clear();
        queueOverflowLogged = false;
    }

    /** Repairs malformed or older serialized values before the manager uses them. */
    public synchronized void repair() {
        if (pendingEvents == null) pendingEvents = new ArrayList<>();
        ArrayList<String> safeEvents = new ArrayList<>();
        for (String event : pendingEvents) {
            if (event == null || !event.matches("[A-Za-z0-9:_-]{1,40}") || safeEvents.contains(event)) continue;
            safeEvents.add(event);
            if (safeEvents.size() >= MAX_PENDING_EVENTS) break;
        }
        pendingEvents = safeEvents;
        if (sensorConfiguration == null || sensorConfiguration.length() > 512) sensorConfiguration = "";
        lastEvent = safeText(lastEvent, 40);
        lastOutcome = safeText(lastOutcome, 120);
        runsInQuotaWindow = Math.max(0, Math.min(60, runsInQuotaWindow));
        scheduledIntervalSeconds = Math.max(-1, Math.min(86_400, scheduledIntervalSeconds));
        scheduledSensorIntervalSeconds = Math.max(-1, Math.min(300, scheduledSensorIntervalSeconds));
        if (quotaWindowStartGameTime < -1L) quotaWindowStartGameTime = -1L;
        if (nextIntervalGameTime < -1L) nextIntervalGameTime = -1L;
        if (nextSensorGameTime < -1L) nextSensorGameTime = -1L;
        if (nextAllowedRunGameTime < 0L) nextAllowedRunGameTime = 0L;
        if (lastRunGameTime < -1L) lastRunGameTime = -1L;
    }

    private static String safeText(String value, int maximum) {
        if (value == null) return "";
        String safe = value.replace('|', '/').replace('\r', ' ').replace('\n', ' ').strip();
        return safe.substring(0, Math.min(maximum, safe.length()));
    }
}
