package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class MoveToNode extends RobotApiFlowNodeDefinition {
    public MoveToNode() {
        super("MOVE_TO", FlowNodeCategory.MOVEMENT, "Move to position", "map-pin",
                "Finds a safe path to integer world coordinates.", "Uses moveTo(x, y, z). The API returns false if no safe path can be found or a movement step exceeds Timeout (1–60 seconds).", "boolean", "move_to",
                null, List.of(
                FlowParameterDefinition.integer("x", "X", true, "0", -30000000.0D, 30000000.0D, "RobotApi argument."),
                FlowParameterDefinition.integer("y", "Y", true, "64", -2048.0D, 2048.0D, "RobotApi argument."),
                FlowParameterDefinition.integer("z", "Z", true, "0", -30000000.0D, 30000000.0D, "RobotApi argument."),
                FlowParameterDefinition.integer("timeout", "Timeout (seconds)", true, "30", 1.0D, 60.0D, "Per-movement-action timeout.")
        ));
    }
}
