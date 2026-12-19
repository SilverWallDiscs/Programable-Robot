package dev.silverwall.programmablerobot.flow.model;

public record FlowLimits(int maxNodes, int maxSerializedBytes, int maxDecompressedBytes) {
    public static final FlowLimits DEFAULT = new FlowLimits(300, 1_048_576, 2_097_152);

    public FlowLimits {
        if (maxNodes < 1 || maxSerializedBytes < 1 || maxDecompressedBytes < maxSerializedBytes) {
            throw new IllegalArgumentException("Invalid workflow limits");
        }
    }
}
