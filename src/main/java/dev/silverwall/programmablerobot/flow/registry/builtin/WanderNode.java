package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class WanderNode extends RobotApiFlowNodeDefinition {
    public WanderNode() {
        super("WANDER", FlowNodeCategory.ACTION, "Wander", "route",
                "Starts autonomous wandering for a duration.", "Set Seconds to 0 for indefinite wandering; positive values are capped at one day by RobotApi.", "void", "wander",
                null, List.of(
                FlowParameterDefinition.integer("seconds", "Seconds", true, "0", 0.0D, 86400.0D, "RobotApi argument.")
        ));
    }
}
