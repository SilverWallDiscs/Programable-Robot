package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class HasItemsNode extends RobotApiFlowNodeDefinition {
    public HasItemsNode() {
        super("HAS_ITEMS", FlowNodeCategory.SENSOR, "Has any items", "package-search",
                "Checks whether the robot hand or inventory contains any items.", "Uses has() and returns a boolean.", "boolean", "has_items",
                null, List.of());
    }
}
