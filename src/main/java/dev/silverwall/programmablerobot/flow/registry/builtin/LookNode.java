package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;
import java.util.Set;

public final class LookNode implements FlowNodeDefinition {
    @Override
    public FlowNodeType createType() {
        return new FlowNodeType("LOOK", FlowNodeCategory.ACTION, "Look", "compass",
                "Turns the robot to face a cardinal direction.", "Accepts north, east, south or west and calls look(direction).",
                List.of(Port.flowInput("in", "In", true), Port.flowOutput("next", "Next")),
                List.of(FlowParameterDefinition.direction("direction", "Direction", true, "north",
                        List.of("north", "east", "south", "west"), "Cardinal direction to face.")),
                Set.of(), "legacy.look");
    }
}
