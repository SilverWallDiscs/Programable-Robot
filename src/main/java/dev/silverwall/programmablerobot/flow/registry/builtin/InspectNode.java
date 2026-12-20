package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class InspectNode extends RobotApiFlowNodeDefinition {
    public InspectNode() {
        super("INSPECT", FlowNodeCategory.SENSOR, "Inspect block", "clipboard-list",
                "Reads structured details about an adjacent block.", "Uses inspect(direction) and stores a Python dictionary containing the inspected block information.", "dict", "inspect",
                null, List.of(
                FlowParameterDefinition.direction("direction", "Direction", true, "front", List.of("front", "back", "left", "right", "up", "down", "north", "south", "east", "west"), "Direction used by RobotApi.")
        ));
    }
}
