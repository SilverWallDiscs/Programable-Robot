package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;
import java.util.Set;

public final class SayNode implements FlowNodeDefinition {
    @Override
    public FlowNodeType createType() {
        return new FlowNodeType("SAY", FlowNodeCategory.SYSTEM, "Say", "message-square",
                "Broadcasts a short message from the robot.", "Calls say(message). Message text is capped by the Robot API.",
                List.of(Port.flowInput("in", "In", true), Port.flowOutput("next", "Next")),
                List.of(FlowParameterDefinition.string("message", "Message", true, "Hello from RobOS!",
                        "Text to broadcast.")),
                Set.of(), "legacy.say");
    }
}
