package dev.silverwall.programmablerobot.flow.model;

import java.util.Objects;

public record Variable(String id, String name, FlowDataType dataType, String initialValue) {
    public Variable {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Variable id cannot be blank");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Variable name cannot be blank");
        dataType = Objects.requireNonNull(dataType, "dataType");
        if (dataType == FlowDataType.FLOW) throw new IllegalArgumentException("Variables cannot use FLOW type");
        initialValue = initialValue == null ? "" : initialValue;
    }
}
