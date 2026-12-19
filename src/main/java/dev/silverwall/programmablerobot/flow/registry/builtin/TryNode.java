package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;

import java.util.List;
import java.util.Set;

public final class TryNode implements FlowNodeDefinition {
    @Override
    public FlowNodeType createType() {
        return new FlowNodeType("TRY", FlowNodeCategory.FLOW, "Try / catch", "shield-alert",
                "Runs a protected path and optionally handles errors and cleanup.",
                "Connect Try and at least one of Catch or Finally. All connected paths must join at Try Merge.",
                List.of(Port.flowInput("in", "In", true),
                        Port.flowOutput("try", "Try"), Port.flowOutput("except", "Catch"),
                        Port.flowOutput("finally", "Finally")),
                List.of(), Set.of(), "control.try");
    }
}
