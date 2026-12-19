package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class UpNode extends RobotApiFlowNodeDefinition {
    public UpNode() {
        super("UP", FlowNodeCategory.MOVEMENT, "Move up", "arrow-up",
                "Requires the JETPACK upgrade and an enabled jetpack.", "Uses up() after the Jetpack node has enabled vertical movement.", "boolean", "up",
                "jetpack", List.of());
    }
}
