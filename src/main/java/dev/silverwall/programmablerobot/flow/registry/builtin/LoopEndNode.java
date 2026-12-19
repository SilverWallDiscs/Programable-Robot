package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;

import java.util.List;
import java.util.Set;

public final class LoopEndNode implements FlowNodeDefinition {
    @Override
    public FlowNodeType createType() {
        return new FlowNodeType("LOOP_END", FlowNodeCategory.FLOW, "Loop end", "corner-down-left",
                "Marks the end of a Repeat or While body.",
                "Connect Continue back to the matching Repeat or While node. This is the only permitted graph back-edge.",
                List.of(Port.flowInput("in", "In", true), Port.flowOutput("continue", "Continue")),
                List.of(), Set.of(), "control.loop_end");
    }
}
