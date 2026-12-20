package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class TransferNode extends RobotApiFlowNodeDefinition {
    public TransferNode() {
        super("TRANSFER", FlowNodeCategory.ACTION, "Transfer items", "arrow-left-right",
                "Moves matching items between robot inventory and the container in front.", "Direction R pulls from storage into the robot; S pushes from robot inventory into storage.", "integer", "transfer",
                null, List.of(
                FlowParameterDefinition.itemId("item", "Item", true, "minecraft:cobblestone", "Namespaced item identifier."),
                FlowParameterDefinition.enumeration("direction", "Direction", true, "r", List.of("r", "s"), "API option."),
                FlowParameterDefinition.integer("amount", "Amount", true, "64", 1.0D, 4096.0D, "RobotApi argument.")
        ));
    }
}
