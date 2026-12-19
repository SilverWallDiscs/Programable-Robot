package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

public final class ScanEntitiesNode extends RobotApiFlowNodeDefinition {
    public ScanEntitiesNode() {
        super("SCAN_ENTITIES", FlowNodeCategory.SENSOR, "Scan entities", "radar",
                "Returns nearby entities and their available details.", "Uses scan_entities(radius). SCANNER increases maximum radius and result count, but is not required for a basic scan.", "list", "scan_entities",
                null, List.of(
                FlowParameterDefinition.integer("radius", "Radius", true, "16", 1.0D, 64.0D, "RobotApi argument.")
        ));
    }
}
