package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class FixPositionNode extends RobotApiFlowNodeDefinition {
    public FixPositionNode() {
        super("FIX_POSITION", FlowNodeCategory.ACTION, "Fix position", "locate-fixed",
                "Centers the robot on the block below its feet.", "Uses fix_position() to correct small positional drift.", "boolean", "fix_position",
                null, List.of());
    }
}
