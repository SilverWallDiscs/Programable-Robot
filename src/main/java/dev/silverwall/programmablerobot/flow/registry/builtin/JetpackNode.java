package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class JetpackNode extends RobotApiFlowNodeDefinition {
    public JetpackNode() {
        super("JETPACK", FlowNodeCategory.MOVEMENT, "Jetpack", "rocket",
                "Enables or disables the robot jetpack.", "Requires the JETPACK upgrade. The result is false if the action cannot be enabled.", "boolean", "jetpack",
                "jetpack", List.of(
                FlowParameterDefinition.bool("enabled", "Enabled", true, "true", "RobotApi argument.")
        ));
    }
}
