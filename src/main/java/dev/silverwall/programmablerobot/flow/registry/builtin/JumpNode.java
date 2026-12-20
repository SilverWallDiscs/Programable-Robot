package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class JumpNode extends RobotApiFlowNodeDefinition {
    public JumpNode() {
        super("JUMP", FlowNodeCategory.MOVEMENT, "Jump", "arrow-up-from-line",
                "Makes the robot jump, optionally toward a cardinal direction.", "Leave Direction empty to jump in place; otherwise use north, east, south or west.", "boolean", "jump",
                null, List.of(
                FlowParameterDefinition.string("direction", "Direction", false, "", "RobotApi argument.")
        ));
    }
}
