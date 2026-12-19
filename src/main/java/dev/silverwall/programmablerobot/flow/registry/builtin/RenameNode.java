package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class RenameNode extends RobotApiFlowNodeDefinition {
    public RenameNode() {
        super("RENAME", FlowNodeCategory.SYSTEM, "Rename robot", "pencil",
                "Changes the robot's persistent display name.", "Uses name(new_name) and returns the resulting name.", "string", "rename",
                null, List.of(
                FlowParameterDefinition.string("name", "New name", true, "Robot", "RobotApi argument.")
        ));
    }
}
