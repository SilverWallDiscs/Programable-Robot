package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;
import java.util.Set;

public final class WhileNode implements FlowNodeDefinition {
    @Override
    public FlowNodeType createType() {
        return new FlowNodeType("WHILE", FlowNodeCategory.FLOW, "While", "repeat-2",
                "Repeats its body while a safe boolean expression remains true.",
                "A global per-run iteration budget prevents a workflow from looping forever.",
                List.of(Port.flowInput("in", "In", true),
                        Port.flowInput("continue", "Continue", false),
                        Port.flowOutput("body", "Body"), Port.flowOutput("done", "Done")),
                List.of(FlowParameterDefinition.string("condition", "Condition", true, "False",
                        "Expression may use declared workflow variables and safe operators.")),
                Set.of(), "control.while");
    }
}
