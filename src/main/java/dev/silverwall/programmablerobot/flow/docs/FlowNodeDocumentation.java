package dev.silverwall.programmablerobot.flow.docs;

import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeRegistry;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Deterministic Markdown renderer for the node registry. */
public final class FlowNodeDocumentation {
    private FlowNodeDocumentation() { }

    public static String renderMarkdown(FlowNodeRegistry registry) {
        StringBuilder out = new StringBuilder();
        out.append("# RobOS Flow node catalog\n\n")
                .append("> Generated from FlowNodeRegistry. Edit the node definition classes, then run generateFlowNodeDocs.\n\n")
                .append("Built-in action and sensor nodes are bound to methods exposed by RobotApi; required upgrade gates are listed per node.\n\n")
                .append("| ID | Category | Node | Ports | Parameters | Required upgrades | Compiler key |\n")
                .append("|---|---|---|---|---|---|---|\n");

        List<FlowNodeType> types = new ArrayList<>(registry.all());
        types.sort(Comparator.comparing((FlowNodeType type) -> type.category().ordinal())
                .thenComparing(FlowNodeType::id));
        for (FlowNodeType type : types) {
            out.append('|').append(escape(type.id()))
                    .append('|').append(escape(type.category().displayName()))
                    .append('|').append(escape(type.title()))
                    .append('|').append(escape(formatPorts(type)))
                    .append('|').append(escape(formatParameters(type)))
                    .append('|').append(escape(type.requiredUpgrades().isEmpty()
                            ? "None" : String.join(", ", type.requiredUpgrades().stream().sorted().toList())))
                    .append('|').append(escape(type.compilerKey())).append("|\n");
        }

        out.append("\n## Node descriptions\n\n");
        for (FlowNodeType type : types) {
            out.append("### ").append(type.id()).append(" — ").append(type.title()).append("\n\n")
                    .append(type.summary()).append("\n\n")
                    .append("**Tooltip:** ").append(type.tooltip()).append("\n\n")
                    .append("**Icon key:** ").append(type.icon()).append("\n\n");
        }

        out.append("## Extending the registry\n\n")
                .append("Create one class implementing FlowNodeDefinition and return a FlowNodeType descriptor, ")
                .append("then add one registry.register(new YourNode()) line to BuiltInFlowNodes.registerAll. ")
                .append("The descriptor declares ports, typed parameters, upgrade IDs and a stable compiler key. ")
                .append("FlowCompiler dispatches registered keys to the structured Python compiler; unknown keys are rejected.\n");
        return out.toString();
    }

    private static String formatPorts(FlowNodeType type) {
        if (type.ports().isEmpty()) return "None";
        List<String> values = new ArrayList<>();
        for (Port port : type.ports()) {
            String direction = port.direction().name().equals("INPUT") ? "IN" : "OUT";
            values.add(direction + " " + port.name() + " [" + port.dataType().name()
                    + (port.required() ? ", required" : "") + "]");
        }
        return String.join("; ", values);
    }

    private static String formatParameters(FlowNodeType type) {
        if (type.parameters().isEmpty()) return "None";
        List<String> values = new ArrayList<>();
        for (FlowParameterDefinition parameter : type.parameters()) {
            String value = parameter.label() + " [" + parameter.type().name() + "]";
            if (parameter.required()) value += " required";
            if (!parameter.defaultValue().isEmpty()) value += " default: " + parameter.defaultValue();
            if (!parameter.options().isEmpty()) value += " options: " + String.join("/", parameter.options());
            values.add(value);
        }
        return String.join("; ", values);
    }

    private static String escape(String value) {
        if (value == null) return "";
        return value.replace("|", "\\|").replace("\n", " ").replace("\r", " ");
    }
}
