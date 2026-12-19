package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class DanceNode extends RobotApiFlowNodeDefinition {
    public DanceNode() {
        super("DANCE", FlowNodeCategory.ACTION, "Dance", "music",
                "Makes the robot dance.", "Uses dance() to start the robot's dancing animation.", "void", "dance",
                null, List.of());
    }
}
