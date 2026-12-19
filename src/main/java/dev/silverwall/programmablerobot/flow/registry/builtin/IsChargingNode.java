package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class IsChargingNode extends RobotApiFlowNodeDefinition {
    public IsChargingNode() {
        super("IS_CHARGING", FlowNodeCategory.SENSOR, "Is charging", "battery-charging",
                "Checks whether the robot is currently charging.", "Uses ischarging() and returns a boolean.", "boolean", "is_charging",
                null, List.of());
    }
}
