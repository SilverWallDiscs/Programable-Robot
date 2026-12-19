package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeRegistry;

/** Built-in nodes. Add one definition class and one registration line for each node type. */
public final class BuiltInFlowNodes {
    private BuiltInFlowNodes() { }

    public static void registerAll(FlowNodeRegistry registry) {
        registry.register(new StartNode());
        registry.register(new MoveNode());
        registry.register(new WaitNode());
        registry.register(new BreakNode());
        registry.register(new LookNode());
        registry.register(new UseNode());
        registry.register(new SayNode());
        registry.register(new IfNode());
        registry.register(new IfMergeNode());
        registry.register(new ForNode());
        registry.register(new WhileNode());
        registry.register(new LoopEndNode());
        registry.register(new TryNode());
        registry.register(new TryMergeNode());
        registry.register(new SetVariableNode());
    }
}
