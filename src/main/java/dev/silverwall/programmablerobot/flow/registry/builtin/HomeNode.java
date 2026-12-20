package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class HomeNode extends RobotApiFlowNodeDefinition {
    public HomeNode() {
        super("HOME", FlowNodeCategory.ACTION, "Return to charging station", "house",
                "Finds the nearest charging station and navigates to it.", "Requires HOME_BEACON. Returns false when no reachable charging station is found.", "boolean", "home",
                "home_beacon", List.of());
    }
}
