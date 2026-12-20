package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class SitNode extends RobotApiFlowNodeDefinition {
    public SitNode() {
        super("SIT", FlowNodeCategory.ACTION, "Sit", "armchair",
                "Makes the robot sit.", "Uses sit() to start the robot's sitting animation.", "void", "sit",
                null, List.of());
    }
}
