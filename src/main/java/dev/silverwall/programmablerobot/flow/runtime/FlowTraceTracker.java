package dev.silverwall.programmablerobot.flow.runtime;

import java.util.Map;
import java.util.NavigableMap;
import java.util.NavigableMap;
import java.util.Optional;

/** Converts generated Python line events into changes of the active visual Flow node. */
public final class FlowTraceTracker {
    public record Transition(String previousNodeId, String activeNodeId, int line) { }

    private final NavigableMap<Integer, String> lineToNodeId;
    private String activeNodeId = "";

    public FlowTraceTracker(Map<Integer, String> sourceMap) {
        java.util.TreeMap<Integer, String> copy = new java.util.TreeMap<>();
        if (sourceMap != null) copy.putAll(sourceMap);
        this.lineToNodeId = java.util.Collections.unmodifiableNavigableMap(copy);
    }

    public synchronized Optional<Transition> onLine(int oneBasedLine) {
        Optional<String> node = nodeForLine(oneBasedLine);
        if (node.isEmpty() || node.get().equals(activeNodeId)) return Optional.empty();

        String previous = activeNodeId;
        activeNodeId = node.get();
        return Optional.of(new Transition(previous, activeNodeId, Math.max(1, oneBasedLine)));
    }

    public synchronized Transition onFailure(int oneBasedLine) {
        String failedNode = nodeForLine(oneBasedLine).orElse(activeNodeId);
        String previous = activeNodeId;
        if (failedNode != null && !failedNode.isBlank()) activeNodeId = failedNode;
        return new Transition(previous, failedNode == null ? "" : failedNode,
                Math.max(1, oneBasedLine));
    }

    public synchronized String activeNodeId() {
        return activeNodeId;
    }

    private Optional<String> nodeForLine(int oneBasedLine) {
        if (oneBasedLine < 1 || lineToNodeId.isEmpty()) return Optional.empty();
        Map.Entry<Integer, String> entry = lineToNodeId.floorEntry(oneBasedLine);
        return entry == null ? Optional.empty() : Optional.ofNullable(entry.getValue());
    }
}
