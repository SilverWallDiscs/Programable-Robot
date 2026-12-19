package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class CanMoveNode extends RobotApiFlowNodeDefinition {
    public CanMoveNode() {
        super("CAN_MOVE", FlowNodeCategory.SENSOR, "Can move", "footprints",
                "Checks whether the next position in a horizontal direction is safe.", "Uses can_move(direction). Only horizontal movement directions are accepted.", "boolean", "can_move",
                null, List.of(
                FlowParameterDefinition.direction("direction", "Direction", true, "forward", List.of("forward", "backward", "left", "right", "north", "south", "east", "west"), "Direction used by RobotApi.")
        ));
    }
}
