package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class HitNode extends RobotApiFlowNodeDefinition {
    public HitNode() {
        super("HIT", FlowNodeCategory.ACTION, "Hit entity", "swords",
                "Attacks the living entity in front of the robot.", "Uses hit(). LONG_ARM increases attack reach when installed; the upgrade is not required for the basic action.", "boolean", "hit",
                null, List.of());
    }
}
