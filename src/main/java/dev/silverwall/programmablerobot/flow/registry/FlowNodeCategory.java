package dev.silverwall.programmablerobot.flow.registry;

/** Palette grouping for a visual node. */
public enum FlowNodeCategory {
    TRIGGER("Triggers"),
    MOVEMENT("Movement"),
    ACTION("Actions"),
    SENSOR("Sensors"),
    FLOW("Flow control"),
    DATA("Data"),
    SYSTEM("System");

    private final String displayName;

    FlowNodeCategory(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
