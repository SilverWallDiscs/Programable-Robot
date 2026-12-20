package dev.silverwall.programmablerobot.flow.model;

import java.util.Objects;

public record Port(String id, String name, PortDirection direction, FlowDataType dataType,
                   boolean isFlow, boolean required) {
    public Port {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Port id cannot be blank");
        name = name == null ? id : name;
        direction = Objects.requireNonNull(direction, "direction");
        dataType = Objects.requireNonNull(dataType, "dataType");
        if (isFlow != (dataType == FlowDataType.FLOW)) {
            throw new IllegalArgumentException("FLOW ports must use FLOW type, and data ports must not");
        }
    }

    public static Port flowInput(String id, String name, boolean required) {
        return new Port(id, name, PortDirection.INPUT, FlowDataType.FLOW, true, required);
    }
    public static Port flowOutput(String id, String name) {
        return new Port(id, name, PortDirection.OUTPUT, FlowDataType.FLOW, true, false);
    }
    public static Port dataInput(String id, String name, FlowDataType type, boolean required) {
        return new Port(id, name, PortDirection.INPUT, type, false, required);
    }
    public static Port dataOutput(String id, String name, FlowDataType type) {
        return new Port(id, name, PortDirection.OUTPUT, type, false, false);
    }

    public static boolean canConnect(Port output, Port input) {
        if (output == null || input == null || output.direction() != PortDirection.OUTPUT
                || input.direction() != PortDirection.INPUT || output.isFlow() != input.isFlow()) return false;
        return output.isFlow()
                ? output.dataType() == FlowDataType.FLOW && input.dataType() == FlowDataType.FLOW
                : input.dataType().accepts(output.dataType());
    }
}
