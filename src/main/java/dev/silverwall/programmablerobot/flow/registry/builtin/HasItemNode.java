package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class HasItemNode extends RobotApiFlowNodeDefinition {
    public HasItemNode() {
        super("HAS_ITEM", FlowNodeCategory.SENSOR, "Has item", "package-check",
                "Checks whether the robot holds at least one matching item.", "Uses has(item) and returns a boolean.", "boolean", "has_item",
                null, List.of(
                FlowParameterDefinition.itemId("item", "Item", true, "minecraft:cobblestone", "Namespaced item identifier.")
        ));
    }
}
