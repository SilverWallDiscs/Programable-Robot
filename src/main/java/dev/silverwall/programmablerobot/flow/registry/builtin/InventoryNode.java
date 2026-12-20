package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class InventoryNode extends RobotApiFlowNodeDefinition {
    public InventoryNode() {
        super("INVENTORY", FlowNodeCategory.SENSOR, "Read inventory", "package",
                "Returns a summary of items in the robot inventory and hand.", "Uses inv() and returns a list of item stack summaries.", "list", "inventory",
                null, List.of());
    }
}
