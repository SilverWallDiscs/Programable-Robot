package dev.silverwall.programmablerobot.flow.model;

public record Connection(String fromNodeId, String outputPortId, String toNodeId, String inputPortId) {
    public Connection {
        if (fromNodeId == null || fromNodeId.isBlank()) throw new IllegalArgumentException("Source node id cannot be blank");
        if (outputPortId == null || outputPortId.isBlank()) throw new IllegalArgumentException("Output port id cannot be blank");
        if (toNodeId == null || toNodeId.isBlank()) throw new IllegalArgumentException("Target node id cannot be blank");
        if (inputPortId == null || inputPortId.isBlank()) throw new IllegalArgumentException("Input port id cannot be blank");
    }
}
