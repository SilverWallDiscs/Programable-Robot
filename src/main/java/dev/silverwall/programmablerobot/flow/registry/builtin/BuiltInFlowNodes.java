package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeRegistry;

/** Built-in legacy nodes. Add one definition class and one registration line for each new node. */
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
    }
}
