package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;

import java.util.List;
import java.util.Set;

public final class BreakNode implements FlowNodeDefinition {
    @Override
    public FlowNodeType createType() {
        return new FlowNodeType("BREAK", FlowNodeCategory.ACTION, "Break block", "pickaxe",
                "Starts mining the block in front of the robot.", "Uses break_block() from the Robot API. Mining reach can depend on the LONG_ARM upgrade.",
                List.of(Port.flowInput("in", "In", true), Port.flowOutput("next", "Next")),
                List.of(), Set.of(), "legacy.break_block");
    }
}
