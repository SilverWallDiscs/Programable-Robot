package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class WgetNode extends RobotApiFlowNodeDefinition {
    public WgetNode() {
        super("WGET", FlowNodeCategory.SYSTEM, "Download file", "download",
                "Downloads a file into the robot program storage.", "Requires NETWORK_MODULE. Uses wget(url, path) and returns the API status message.", "string", "wget",
                "network_module", List.of(
                FlowParameterDefinition.string("url", "URL", true, "https://example.com/main.py", "RobotApi argument."),
                FlowParameterDefinition.string("path", "Destination path", true, "main.py", "RobotApi argument.")
        ));
    }
}
