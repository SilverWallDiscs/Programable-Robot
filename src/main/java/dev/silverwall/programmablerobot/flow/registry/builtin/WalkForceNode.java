package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class WalkForceNode extends RobotApiFlowNodeDefinition {
    public WalkForceNode() {
        super("WALK_FORCE", FlowNodeCategory.MOVEMENT, "Force walk", "footprints",
                "Moves the robot with its forced walking action.", "Uses walk_force(direction). Valid horizontal directions match Move.", "boolean", "walk_force",
                null, List.of(
                FlowParameterDefinition.direction("direction", "Direction", true, "forward", List.of("forward", "backward", "left", "right", "north", "south", "east", "west"), "Direction used by RobotApi.")
        ));
    }
}
