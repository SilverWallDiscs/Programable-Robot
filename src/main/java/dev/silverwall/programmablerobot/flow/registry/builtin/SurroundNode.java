package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class SurroundNode extends RobotApiFlowNodeDefinition {
    public SurroundNode() {
        super("SURROUND", FlowNodeCategory.SENSOR, "Read surroundings", "scan",
                "Reads adjacent blocks and a short line ahead of the robot.", "Uses surround() and returns a dictionary containing up/down/cardinal and forward readings.", "dict", "surround",
                null, List.of());
    }
}
