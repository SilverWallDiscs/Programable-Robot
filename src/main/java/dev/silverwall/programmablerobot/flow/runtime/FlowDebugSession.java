package dev.silverwall.programmablerobot.flow.runtime;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * A thread-safe debugger gate for one Flow execution.
 * Waiting happens only on the dedicated Python worker, never on Minecraft's server thread.
 */
public final class FlowDebugSession {
    public static final int MAX_BREAKPOINTS = 32;
    public static final int MAX_HISTORY = 24;
    public static final int MAX_WATCHES = 12;
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9_-]{1,96}");
    private static final Pattern SECRET_NAME =
            Pattern.compile("(?i).*(password|passwd|secret|token|api.?key|authorization|credential).*");

    private final Set<String> breakpoints;
    private final ArrayDeque<String> history = new ArrayDeque<>();
    private final LinkedHashMap<String, String> watches = new LinkedHashMap<>();

    private String activeNodeId = "";
    private String state = "RUNNING";
    private String stepFromNode = "";
    private boolean pauseRequested;
    private boolean paused;
    private boolean stepping;
    private boolean terminal;

    public FlowDebugSession(Collection<String> breakpointIds) {
        TreeSet<String> safe = new TreeSet<>();
        if (breakpointIds != null) {
            for (String id : breakpointIds) {
                if (id != null && SAFE_ID.matcher(id).matches()) {
                    safe.add(id);
                    if (safe.size() >= MAX_BREAKPOINTS) break;
                }
            }
        }
        breakpoints = Set.copyOf(safe);
    }

    /** Called immediately before generated Python enters a different visual node. */
    public synchronized boolean enterNode(String nodeId, int line, Map<String, String> values) {
        if (terminal || nodeId == null || nodeId.isBlank()) return false;
        activeNodeId = safe(nodeId, 96);
        updateWatches(values);
        addHistory(activeNodeId, "ENTER");

        boolean hitBreakpoint = breakpoints.contains(activeNodeId);
        boolean finishedStep = stepping && !activeNodeId.equals(stepFromNode);
        if (hitBreakpoint || pauseRequested || finishedStep) {
            paused = true;
            pauseRequested = false;
            stepping = false;
            state = "PAUSED";
            addHistory(activeNodeId, hitBreakpoint ? "BREAKPOINT" : (finishedStep ? "STEP" : "PAUSE"));
            return true;
        }
        state = "RUNNING";
        return false;
    }

    /** Waits while paused. This method must only be called by the Python worker. */
    public synchronized boolean awaitResume() {
        while (paused && !terminal) {
            try {
                wait();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                terminal = true;
                paused = false;
                state = "STOPPED";
                addHistory(activeNodeId, "INTERRUPTED");
            }
        }
        return !terminal;
    }

    /** Requests a pause at the next Flow node boundary. */
    public synchronized boolean requestPause() {
        if (terminal) return false;
        if (paused) return true;
        pauseRequested = true;
        state = "PAUSE PENDING";
        addHistory(activeNodeId, "PAUSE REQUESTED");
        return true;
    }

    public synchronized boolean resume() {
        if (terminal || (!paused && !pauseRequested)) return false;
        paused = false;
        pauseRequested = false;
        stepping = false;
        state = "RUNNING";
        addHistory(activeNodeId, "RESUMED");
        notifyAll();
        return true;
    }

    /** Executes the current node and pauses again when a different node is entered. */
    public synchronized boolean step() {
        if (terminal || !paused) return false;
        paused = false;
        pauseRequested = false;
        stepping = true;
        stepFromNode = activeNodeId;
        state = "STEPPING";
        addHistory(activeNodeId, "STEP");
        notifyAll();
        return true;
    }

    public synchronized void finish(String outcome) {
        terminal = true;
        paused = false;
        pauseRequested = false;
        stepping = false;
        state = safe(outcome == null ? "FINISHED" : outcome.toUpperCase(java.util.Locale.ROOT), 16);
        addHistory(activeNodeId, state);
        notifyAll();
    }

    public synchronized void stop() {
        finish("STOPPED");
    }

    public synchronized boolean isPaused() { return paused; }
    public synchronized boolean isTerminal() { return terminal; }
    public synchronized String activeNodeId() { return activeNodeId; }
    public synchronized String state() { return state; }

    public String breakpointsText() {
        return String.join("\n", new TreeSet<>(breakpoints));
    }

    public synchronized String watchText() {
        List<String> lines = new ArrayList<>();
        watches.forEach((name, value) -> lines.add(name + "|" + value));
        return String.join("\n", lines);
    }

    public synchronized String historyText() {
        return String.join("\n", history);
    }

    private void updateWatches(Map<String, String> source) {
        watches.clear();
        if (source == null) return;
        source.forEach((rawName, rawValue) -> {
            if (watches.size() >= MAX_WATCHES || rawName == null || rawValue == null) return;
            String name = rawName.strip();
            if (name.isEmpty() || name.startsWith("_") || name.equals("robot")
                    || SECRET_NAME.matcher(name).matches() || !SAFE_ID.matcher(name).matches()) return;
            String value = rawValue.replace('|', '/').replace('\r', ' ').replace('\n', ' ').strip();
            watches.put(name, value.substring(0, Math.min(96, value.length())));
        });
    }

    private void addHistory(String nodeId, String outcome) {
        String entry = System.currentTimeMillis() + "|" + safe(nodeId, 96) + "|" + safe(outcome, 24);
        history.addLast(entry);
        while (history.size() > MAX_HISTORY) history.removeFirst();
    }

    private static String safe(String value, int maximum) {
        if (value == null) return "";
        String normalized = value.replace('|', '/').replace('\r', ' ').replace('\n', ' ').strip();
        return normalized.substring(0, Math.min(maximum, normalized.length()));
    }
}
