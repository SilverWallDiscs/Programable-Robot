package dev.silverwall.programmablerobot.client.robos;

/** Shared RobOS palette. Keep all desktop colors in one place for later apps. */
public final class RobOSTheme {
    private RobOSTheme() {}

    public static final int BACKGROUND = 0xFF07111F;
    public static final int BACKGROUND_ALT = 0xFF0B1A2B;
    public static final int PANEL = 0xFF10243A;
    public static final int PANEL_HOVER = 0xFF17334D;
    public static final int BORDER = 0xFF24506A;
    public static final int CYAN = 0xFF4DEBFF;
    public static final int CYAN_DIM = 0xFF1E91A8;
    public static final int TEXT = 0xFFE5F7FF;
    public static final int MUTED = 0xFF7FA5B8;
    public static final int GREEN = 0xFF63F5B0;
    public static final int AMBER = 0xFFFFC76A;
    public static final int RED = 0xFFFF667D;

    public static int accent(String color) {
        if (color == null) return 0xFF55C8FF;
        return switch (color.toLowerCase()) {
            case "white" -> 0xFFE8F0F4;
            case "orange" -> 0xFFE79B48;
            case "magenta" -> 0xFFD65BC7;
            case "yellow" -> 0xFFFFD84D;
            case "lime" -> 0xFF8AE660;
            case "pink" -> 0xFFFF94BF;
            case "gray" -> 0xFF8997A4;
            case "light_gray" -> 0xFFBBC5CE;
            case "cyan" -> 0xFF40DCE8;
            case "purple" -> 0xFFAD83FF;
            case "blue" -> 0xFF568BFF;
            case "brown" -> 0xFFAA7854;
            case "green" -> 0xFF55C98A;
            case "red" -> 0xFFFF626C;
            case "black" -> 0xFF52616D;
            default -> 0xFF55C8FF;
        };
    }
}
