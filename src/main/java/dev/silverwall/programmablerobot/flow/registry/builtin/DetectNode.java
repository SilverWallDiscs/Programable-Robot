package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class DetectNode extends RobotApiFlowNodeDefinition {
    public DetectNode() {
        super("DETECT", FlowNodeCategory.SENSOR, "Detect block", "scan",
                "Reads the block identifier adjacent to the robot in a direction.", "Uses detect(direction). Invalid directions return minecraft:air.", "string", "detect",
                null, List.of(
                FlowParameterDefinition.direction("direction", "Direction", true, "front", List.of("front", "back", "left", "right", "up", "down", "north", "south", "east", "west"), "Direction used by RobotApi.")
        ));
    }
}
