package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class UseItemNode extends RobotApiFlowNodeDefinition {
    public UseItemNode() {
        super("USE_ITEM", FlowNodeCategory.ACTION, "Use inventory item", "hand",
                "Uses a matching item from the hand or inventory on the current target.", "Uses the overload use(item). The item stays in its original slot after the interaction.", "string", "use_item",
                null, List.of(
                FlowParameterDefinition.itemId("item", "Item", true, "minecraft:bone_meal", "Namespaced item identifier.")
        ));
    }
}
