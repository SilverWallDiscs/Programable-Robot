package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;
import java.util.Set;

public final class ForNode implements FlowNodeDefinition {
    @Override
    public FlowNodeType createType() {
        return new FlowNodeType("FOR", FlowNodeCategory.FLOW, "Repeat", "repeat",
                "Repeats its body a fixed number of times.",
                "The body must finish at a Loop End node connected back to this node's Continue input.",
                List.of(Port.flowInput("in", "In", true),
                        Port.flowInput("continue", "Continue", false),
                        Port.flowOutput("body", "Body"), Port.flowOutput("done", "Done")),
                List.of(FlowParameterDefinition.integer("value", "Iterations", true, "10",
                        0.0D, 100_000.0D, "Number of repetitions.")),
                Set.of(), "control.for");
    }
}
