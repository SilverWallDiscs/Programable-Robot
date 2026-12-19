package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class StopWanderNode extends RobotApiFlowNodeDefinition {
    public StopWanderNode() {
        super("STOP_WANDER", FlowNodeCategory.ACTION, "Stop wandering", "octagon-x",
                "Stops autonomous wandering.", "Uses stop_wander() and does not require an upgrade.", "void", "stop_wander",
                null, List.of());
    }
}
