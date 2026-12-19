package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;
import java.util.Set;

public final class MoveNode implements FlowNodeDefinition {
    @Override
    public FlowNodeType createType() {
        return new FlowNodeType("MOVE", FlowNodeCategory.MOVEMENT, "Move", "move",
                "Moves the robot one step in a horizontal direction.", "The robot faces and walks in the selected relative or cardinal direction.",
                List.of(Port.flowInput("in", "In", true), Port.flowOutput("next", "Next")),
                List.of(FlowParameterDefinition.direction("direction", "Direction", true, "forward",
                        List.of("forward", "backward", "left", "right", "north", "south", "east", "west"),
                        "Relative direction or cardinal compass direction.")),
                Set.of(), "legacy.move");
    }
}
