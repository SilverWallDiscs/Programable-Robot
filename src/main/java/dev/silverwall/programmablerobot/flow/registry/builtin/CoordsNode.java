package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class CoordsNode extends RobotApiFlowNodeDefinition {
    public CoordsNode() {
        super("COORDS", FlowNodeCategory.SENSOR, "Read coordinates", "map-pin",
                "Reads the robot's current world coordinates.", "Uses coords() and returns a dictionary with x, y and z values.", "dict", "coords",
                null, List.of());
    }
}
