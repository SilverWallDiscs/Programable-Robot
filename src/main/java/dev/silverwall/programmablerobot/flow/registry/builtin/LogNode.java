package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class LogNode extends RobotApiFlowNodeDefinition {
    public LogNode() {
        super("LOG", FlowNodeCategory.SYSTEM, "Write log", "file-text",
                "Writes an informational message to the robot log.", "Uses log(message). Messages are limited to 500 characters by RobotApi.", "void", "log",
                null, List.of(
                FlowParameterDefinition.string("message", "Message", true, "RobOS log entry", "RobotApi argument.")
        ));
    }
}
