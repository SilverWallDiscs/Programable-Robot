package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;

import java.util.List;
import java.util.Set;

public final class IfMergeNode implements FlowNodeDefinition {
    @Override
    public FlowNodeType createType() {
        return new FlowNodeType("IF_MERGE", FlowNodeCategory.FLOW, "Merge branches", "git-merge",
                "Joins the true and false paths of an If node.",
                "Connect each completed branch to its matching input. The next output resumes after the conditional.",
                List.of(Port.flowInput("true", "True", true),
                        Port.flowInput("false", "False", false),
                        Port.flowOutput("next", "Next")),
                List.of(), Set.of(), "control.if_merge");
    }
}
