package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;

import java.util.List;
import java.util.Set;

public final class StartNode implements FlowNodeDefinition {
    @Override
    public FlowNodeType createType() {
        return new FlowNodeType("START", FlowNodeCategory.TRIGGER, "Start", "play",
                "Entry point for a workflow.", "Begins the workflow when its trigger fires.",
                List.of(Port.flowOutput("next", "Next")),
                List.of(dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition.string(
                        "value", "Label", false, "Program starts", "Optional label for the workflow entry point.")),
                Set.of(), "legacy.start");
    }
}
