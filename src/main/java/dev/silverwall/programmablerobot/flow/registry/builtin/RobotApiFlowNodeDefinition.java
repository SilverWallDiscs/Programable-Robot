package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeDefinition;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Shared descriptor builder for nodes backed by a concrete RobotApi method. */
public abstract class RobotApiFlowNodeDefinition implements FlowNodeDefinition {
    private final String id;
    private final FlowNodeCategory category;
    private final String title;
    private final String icon;
    private final String summary;
    private final String tooltip;
    private final String resultKind;
    private final String operation;
    private final String requiredUpgrade;
    private final List<FlowParameterDefinition> parameters;

    protected RobotApiFlowNodeDefinition(String id, FlowNodeCategory category, String title, String icon,
                                         String summary, String tooltip, String resultKind, String operation,
                                         String requiredUpgrade, List<FlowParameterDefinition> parameters) {
        this.id = id;
        this.category = category;
        this.title = title;
        this.icon = icon;
        this.summary = summary;
        this.tooltip = tooltip;
        this.resultKind = resultKind;
        this.operation = operation;
        this.requiredUpgrade = requiredUpgrade;
        this.parameters = List.copyOf(parameters);
    }

    @Override
    public final FlowNodeType createType() {
        List<FlowParameterDefinition> allParameters = new ArrayList<>(parameters);
        if (!"void".equals(resultKind)) {
            allParameters.add(FlowParameterDefinition.string("result", "Result variable", false, "",
                    "Optional workflow variable to store this return value. Leave blank to write it to the robot log."));
        }
        Set<String> upgrades = requiredUpgrade == null || requiredUpgrade.isBlank()
                ? Set.of() : Set.of(requiredUpgrade);
        return new FlowNodeType(id, category, title, icon, summary, tooltip,
                List.of(Port.flowInput("in", "In", true), Port.flowOutput("next", "Next")),
                allParameters, upgrades, "api." + resultKind + "." + operation);
    }
}
