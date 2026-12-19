package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class PlantNode extends RobotApiFlowNodeDefinition {
    public PlantNode() {
        super("PLANT", FlowNodeCategory.ACTION, "Plant seed", "sprout",
                "Plants a seed item on farmland in front of the robot.", "Requires FARMING_MODULE and the selected seed item in the robot hand or inventory.", "boolean", "plant",
                "farming_module", List.of(
                FlowParameterDefinition.itemId("item", "Seed item", true, "minecraft:wheat_seeds", "Namespaced item identifier.")
        ));
    }
}
