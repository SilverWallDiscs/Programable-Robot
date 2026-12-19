package dev.silverwall.programmablerobot.flow.registry;

/** Implement once per node class and register it in BuiltInFlowNodes. */
public interface FlowNodeDefinition {
    FlowNodeType createType();
}
