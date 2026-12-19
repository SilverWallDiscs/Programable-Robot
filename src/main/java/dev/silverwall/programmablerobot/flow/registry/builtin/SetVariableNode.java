package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;
import java.util.Set;

public final class SetVariableNode implements FlowNodeDefinition {
    @Override
    public FlowNodeType createType() {
        return new FlowNodeType("SET", FlowNodeCategory.DATA, "Set variable", "variable",
                "Assigns a safe expression to a declared workflow variable.",
                "The target must be a workflow variable. Values may use existing variables, literals and safe operators.",
                List.of(Port.flowInput("in", "In", true), Port.flowOutput("next", "Next")),
                List.of(FlowParameterDefinition.string("name", "Variable", true, "counter",
                                "Name of a declared workflow variable."),
                        FlowParameterDefinition.string("value", "Value", true, "0",
                                "Expression to assign to the variable.")),
                Set.of(), "data.set_variable");
    }
}
