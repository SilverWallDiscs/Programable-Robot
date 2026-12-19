package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;
import java.util.Set;

public final class WaitNode implements FlowNodeDefinition {
    @Override
    public FlowNodeType createType() {
        return new FlowNodeType("WAIT", FlowNodeCategory.FLOW, "Wait", "timer",
                "Pauses the current workflow for a duration.", "Wait duration is expressed in seconds and is limited to 30 seconds by the legacy node.",
                List.of(Port.flowInput("in", "In", true), Port.flowOutput("next", "Next")),
                List.of(FlowParameterDefinition.duration("seconds", "Seconds", true, "1.0", 0.0D, 30.0D,
                        "Duration to wait, in seconds.")),
                Set.of(), "legacy.wait");
    }
}
