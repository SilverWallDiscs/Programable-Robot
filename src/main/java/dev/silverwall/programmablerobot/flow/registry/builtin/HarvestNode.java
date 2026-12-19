package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class HarvestNode extends RobotApiFlowNodeDefinition {
    public HarvestNode() {
        super("HARVEST", FlowNodeCategory.ACTION, "Harvest crop", "wheat",
                "Harvests a mature crop in front of the robot.", "Requires FARMING_MODULE. The API may replant a seed automatically after a successful harvest.", "boolean", "harvest",
                "farming_module", List.of());
    }
}
