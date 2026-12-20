package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;
import java.util.Set;

public final class SubworkflowNode implements FlowNodeDefinition {
    @Override
    public FlowNodeType createType() {
        return new FlowNodeType("SUBWORKFLOW", FlowNodeCategory.FLOW, "Subworkflow", "workflow",
                "Runs a reusable .rflow module from the robot's modules folder.",
                "Input and output bindings are checked against the module's typed in_ and out_ variables.",
                List.of(Port.flowInput("in", "In", true), Port.flowOutput("next", "Next")),
                List.of(
                        FlowParameterDefinition.string("module", "Module path", true, "modules/example.rflow",
                                "Relative module path. Only files under modules/ are allowed."),
                        FlowParameterDefinition.string("inputs", "Input bindings", false, "",
                                "Comma-separated moduleInput=callerVariable pairs, for example amount=count."),
                        FlowParameterDefinition.string("outputs", "Output bindings", false, "",
                                "Comma-separated moduleOutput=callerVariable pairs, for example result=total.")
                ),
                Set.of(), "module.call");
    }
}
