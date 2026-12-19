package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;

import java.util.List;
import java.util.Set;

public final class UseNode implements FlowNodeDefinition {
    @Override
    public FlowNodeType createType() {
        return new FlowNodeType("USE", FlowNodeCategory.ACTION, "Use", "hand",
                "Uses the item in the robot's hand on its current target.", "Calls use() and returns to the next flow node after the interaction completes.",
                List.of(Port.flowInput("in", "In", true), Port.flowOutput("next", "Next")),
                List.of(), Set.of(), "legacy.use");
    }
}
