package dev.silverwall.programmablerobot.flow.model;

public enum FlowDataType {
    FLOW(0xFF8B9AAA), NUMBER(0xFF64B5F6), BOOL(0xFFE6C45A), STRING(0xFF81C784),
    POS(0xFFBA8DE3), DIRECTION(0xFF4DD0E1), ITEM_ID(0xFFFFB74D), BLOCK_ID(0xFFFF8A65),
    LIST(0xFF90A4AE), DICT(0xFF78909C), ANY(0xFFB0BEC5);

    private final int colorArgb;
    FlowDataType(int colorArgb) { this.colorArgb = colorArgb; }
    public int colorArgb() { return colorArgb; }

    /** Conservative implicit conversions; structured values are never stringified implicitly. */
    public boolean accepts(FlowDataType source) {
        if (source == null) return false;
        if (this == ANY || source == ANY || this == source) return true;
        return this == STRING && switch (source) {
            case NUMBER, BOOL, DIRECTION, ITEM_ID, BLOCK_ID -> true;
            default -> false;
        };
    }
}
