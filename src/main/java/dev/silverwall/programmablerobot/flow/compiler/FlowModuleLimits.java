package dev.silverwall.programmablerobot.flow.compiler;

/**
 * Aggregate dependency limits for one server-side Flow compilation.
 * Each individual .rflow document is additionally capped by FlowLimits.maxSerializedBytes().
 */
public record FlowModuleLimits(int maxDepth, int maxModules, int maxTotalNodes, int maxTotalBytes) {
    public static final FlowModuleLimits DEFAULT = new FlowModuleLimits(8, 32, 900, 2_097_152);

    public FlowModuleLimits {
        if (maxDepth < 1 || maxModules < 1 || maxTotalNodes < 1 || maxTotalBytes < 1) {
            throw new IllegalArgumentException("Invalid Flow module limits");
        }
    }
}
