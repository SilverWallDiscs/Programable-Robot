package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class PastebinNode extends RobotApiFlowNodeDefinition {
    public PastebinNode() {
        super("PASTEBIN", FlowNodeCategory.SYSTEM, "Import Pastebin", "file-down",
                "Downloads a Pastebin paste into robot program storage.", "Requires NETWORK_MODULE. Uses pastebin(paste_id, path) and returns the API status message.", "string", "pastebin",
                "network_module", List.of(
                FlowParameterDefinition.string("paste_id", "Paste ID", true, "abc123", "RobotApi argument."),
                FlowParameterDefinition.string("path", "Destination path", true, "main.py", "RobotApi argument.")
        ));
    }
}
