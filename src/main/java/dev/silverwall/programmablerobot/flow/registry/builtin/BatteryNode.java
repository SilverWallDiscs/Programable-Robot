package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class BatteryNode extends RobotApiFlowNodeDefinition {
    public BatteryNode() {
        super("BATTERY", FlowNodeCategory.SENSOR, "Read battery", "battery",
                "Reads the robot's current battery percentage.", "Uses battery() and returns a number.", "integer", "battery",
                null, List.of());
    }
}
