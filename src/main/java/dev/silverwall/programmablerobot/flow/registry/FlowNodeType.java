package dev.silverwall.programmablerobot.flow.registry;

import dev.silverwall.programmablerobot.flow.model.Port;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Immutable node descriptor registered in the Flow SDK.
 *
 * <p>compilerKey is a stable dispatch identifier. The actual compiler binding
 * is introduced with the validator/compiler in Phase 3.</p>
 */
public record FlowNodeType(
        String id,
        FlowNodeCategory category,
        String title,
        String icon,
        String summary,
        String tooltip,
        List<Port> ports,
        List<FlowParameterDefinition> parameters,
        Set<String> requiredUpgrades,
        String compilerKey
) {
    public FlowNodeType {
        if (id == null || !id.matches("[A-Z][A-Z0-9_]*")) {
            throw new IllegalArgumentException("Node id must be an uppercase stable identifier");
        }
        if (category == null) throw new IllegalArgumentException("Node category cannot be null");
        if (title == null || title.isBlank()) throw new IllegalArgumentException("Node title cannot be blank");
        if (icon == null || icon.isBlank()) throw new IllegalArgumentException("Node icon cannot be blank");
        summary = summary == null ? "" : summary;
        tooltip = tooltip == null ? "" : tooltip;
        compilerKey = compilerKey == null || compilerKey.isBlank() ? id.toLowerCase(java.util.Locale.ROOT) : compilerKey;

        ports = ports == null ? List.of() : List.copyOf(ports);
        parameters = parameters == null ? List.of() : List.copyOf(parameters);
        requiredUpgrades = requiredUpgrades == null ? Set.of() : Set.copyOf(requiredUpgrades);

        Set<String> portIds = new HashSet<>();
        for (Port port : ports) {
            if (port == null || !portIds.add(port.id())) {
                throw new IllegalArgumentException("Node '" + id + "' has a null or duplicate port");
            }
        }
        Set<String> parameterIds = new HashSet<>();
        for (FlowParameterDefinition parameter : parameters) {
            if (parameter == null || !parameterIds.add(parameter.id())) {
                throw new IllegalArgumentException("Node '" + id + "' has a null or duplicate parameter");
            }
        }
        for (String upgrade : requiredUpgrades) {
            if (upgrade == null || !upgrade.matches("[a-z0-9_]+")) {
                throw new IllegalArgumentException("Upgrade IDs must be lowercase stable identifiers");
            }
        }
    }

    public Port findPort(String portId) {
        if (portId == null) return null;
        return ports.stream().filter(port -> port.id().equals(portId)).findFirst().orElse(null);
    }

    public FlowParameterDefinition findParameter(String parameterId) {
        if (parameterId == null) return null;
        return parameters.stream().filter(parameter -> parameter.id().equals(parameterId)).findFirst().orElse(null);
    }
}
