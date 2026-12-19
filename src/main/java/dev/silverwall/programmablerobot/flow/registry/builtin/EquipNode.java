package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class EquipNode extends RobotApiFlowNodeDefinition {
    public EquipNode() {
        super("EQUIP", FlowNodeCategory.ACTION, "Equip item", "hand",
                "Moves a matching item from inventory into the robot hand.", "Uses equip(item). The previous hand stack is moved back into the selected inventory slot.", "boolean", "equip",
                null, List.of(
                FlowParameterDefinition.itemId("item", "Item", true, "minecraft:stone", "Namespaced item identifier.")
        ));
    }
}
