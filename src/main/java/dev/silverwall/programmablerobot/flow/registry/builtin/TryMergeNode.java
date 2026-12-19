package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;

import java.util.List;
import java.util.Set;

public final class TryMergeNode implements FlowNodeDefinition {
    @Override
    public FlowNodeType createType() {
        return new FlowNodeType("TRY_MERGE", FlowNodeCategory.FLOW, "Merge try paths", "git-merge",
                "Joins the Try, Catch and Finally paths.",
                "Every connected path must reach this merge before normal execution resumes.",
                List.of(Port.flowInput("try", "Try", true),
                        Port.flowInput("except", "Catch", false),
                        Port.flowInput("finally", "Finally", false),
                        Port.flowOutput("next", "Next")),
                List.of(), Set.of(), "control.try_merge");
    }
}
