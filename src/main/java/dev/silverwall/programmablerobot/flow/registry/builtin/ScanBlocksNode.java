package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class ScanBlocksNode extends RobotApiFlowNodeDefinition {
    public ScanBlocksNode() {
        super("SCAN_BLOCKS", FlowNodeCategory.SENSOR, "Scan blocks", "search",
                "Searches loaded chunks for a specific block identifier.", "Requires SCANNER. The API searches a radius up to 32 blocks and returns at most 32 matches.", "list", "scan_blocks",
                "scanner", List.of(
                FlowParameterDefinition.blockId("block", "Block ID", true, "minecraft:stone", "Namespaced block identifier."),
                FlowParameterDefinition.integer("radius", "Radius", true, "16", 1.0D, 32.0D, "RobotApi argument.")
        ));
    }
}
