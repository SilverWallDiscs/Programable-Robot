package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class DropNode extends RobotApiFlowNodeDefinition {
    public DropNode() {
        super("DROP", FlowNodeCategory.ACTION, "Drop items", "package-open",
                "Drops a matching item from the robot hand or inventory.", "Leave Item empty to drop the entire held stack. Otherwise drops up to Amount matching items.", "integer", "drop",
                null, List.of(
                FlowParameterDefinition.itemId("item", "Item", false, "", "Optional namespaced item identifier."),
                FlowParameterDefinition.integer("amount", "Amount", true, "64", 1.0D, 64.0D, "RobotApi argument.")
        ));
    }
}
