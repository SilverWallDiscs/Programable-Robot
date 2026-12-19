package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class LookingNode extends RobotApiFlowNodeDefinition {
    public LookingNode() {
        super("LOOKING", FlowNodeCategory.SENSOR, "Look at target", "scan-eye",
                "Reads the entity or block identifier in the robot's line of sight.", "Uses looking(distance). LONG_ARM raises the maximum reach from 32 to 64; the base sensor works without it.", "string", "looking",
                null, List.of(
                FlowParameterDefinition.integer("distance", "Distance", true, "5", 1.0D, 64.0D, "RobotApi argument.")
        ));
    }
}
