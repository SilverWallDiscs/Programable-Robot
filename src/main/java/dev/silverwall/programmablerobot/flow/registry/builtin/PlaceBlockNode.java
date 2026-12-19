package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class PlaceBlockNode extends RobotApiFlowNodeDefinition {
    public PlaceBlockNode() {
        super("PLACE_BLOCK", FlowNodeCategory.ACTION, "Place block", "blocks",
                "Places the block item currently held by the robot.", "Uses place_block() and returns false when the hand is empty or placement fails.", "boolean", "place_block",
                null, List.of());
    }
}
