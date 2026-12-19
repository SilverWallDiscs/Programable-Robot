package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;
import java.util.Set;

public final class IfNode implements FlowNodeDefinition {
    @Override
    public FlowNodeType createType() {
        return new FlowNodeType("IF", FlowNodeCategory.FLOW, "If / else", "git-branch",
                "Runs one of two paths based on a boolean expression.",
                "Expressions can use declared workflow variables, literals, comparisons and boolean operators.",
                List.of(Port.flowInput("in", "In", true),
                        Port.flowOutput("true", "True"), Port.flowOutput("false", "False")),
                List.of(FlowParameterDefinition.string("condition", "Condition", true, "True",
                        "Safe expression evaluated as a Python boolean expression.")),
                Set.of(), "control.if");
    }
}
