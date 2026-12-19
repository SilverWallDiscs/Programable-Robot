package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class DownNode extends RobotApiFlowNodeDefinition {
    public DownNode() {
        super("DOWN", FlowNodeCategory.MOVEMENT, "Move down", "arrow-down",
                "Requires the JETPACK upgrade and an enabled jetpack.", "Uses down() after the Jetpack node has enabled vertical movement.", "boolean", "down",
                "jetpack", List.of());
    }
}
