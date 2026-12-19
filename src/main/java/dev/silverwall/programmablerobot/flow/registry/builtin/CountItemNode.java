package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class CountItemNode extends RobotApiFlowNodeDefinition {
    public CountItemNode() {
        super("COUNT_ITEM", FlowNodeCategory.SENSOR, "Count item", "hash",
                "Counts matching items in the robot hand and inventory.", "Uses inv(item) and returns the total stack count.", "integer", "count_item",
                null, List.of(
                FlowParameterDefinition.itemId("item", "Item", true, "minecraft:cobblestone", "Namespaced item identifier.")
        ));
    }
}
