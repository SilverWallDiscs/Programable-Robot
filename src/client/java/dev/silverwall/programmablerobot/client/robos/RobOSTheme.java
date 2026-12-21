package dev.silverwall.programmablerobot.client.robos;

/** Shared RobOS palette. Presentation changes are global to existing and new windows. */
public final class RobOSTheme {
    private RobOSTheme() {}

    public static int BACKGROUND = 0xFF07111F;
    public static int BACKGROUND_ALT = 0xFF0B1A2B;
    public static int PANEL = 0xFF10243A;
    public static int PANEL_HOVER = 0xFF17334D;
    public static int BORDER = 0xFF24506A;
    public static int CYAN = 0xFF4DEBFF;
    public static int CYAN_DIM = 0xFF1E91A8;
    public static int TEXT = 0xFFE5F7FF;
    public static int MUTED = 0xFF7FA5B8;
    public static int GREEN = 0xFF63F5B0;
    public static int AMBER = 0xFFFFC76A;
    public static int RED = 0xFFFF667D;

    private static String activeTheme = "midnight";
    private static String activeAccent = "cyan";

    public static void apply(String theme, String accent) {
        activeTheme = normalizeTheme(theme);
        activeAccent = normalizeAccent(accent);
        switch (activeTheme) {
            case "graphite" -> {
                BACKGROUND = 0xFF10151D;
                BACKGROUND_ALT = 0xFF171F2A;
                PANEL = 0xFF202B38;
                PANEL_HOVER = 0xFF2B3948;
                BORDER = 0xFF415568;
                TEXT = 0xFFE7EDF3;
                MUTED = 0xFF91A2B1;
                GREEN = 0xFF78D5A8;
                AMBER = 0xFFE9B969;
                RED = 0xFFFF7788;
            }
            case "ocean" -> {
                BACKGROUND = 0xFF041722;
                BACKGROUND_ALT = 0xFF082331;
                PANEL = 0xFF0D3042;
                PANEL_HOVER = 0xFF15445A;
                BORDER = 0xFF236078;
                TEXT = 0xFFE2F6FA;
                MUTED = 0xFF83B2BF;
                GREEN = 0xFF70E7C0;
                AMBER = 0xFFFFC875;
                RED = 0xFFFF718A;
            }
            default -> {
                BACKGROUND = 0xFF07111F;
                BACKGROUND_ALT = 0xFF0B1A2B;
                PANEL = 0xFF10243A;
                PANEL_HOVER = 0xFF17334D;
                BORDER = 0xFF24506A;
                TEXT = 0xFFE5F7FF;
                MUTED = 0xFF7FA5B8;
                GREEN = 0xFF63F5B0;
                AMBER = 0xFFFFC76A;
                RED = 0xFFFF667D;
            }
        }
        CYAN = accentColor(activeAccent);
        CYAN_DIM = blend(CYAN, BACKGROUND_ALT, 0.52D);
    }

    public static String activeTheme() { return activeTheme; }
    public static String activeAccent() { return activeAccent; }

    public static int accent(String color) {
        if (color == null) return CYAN;
        return switch (color.toLowerCase(java.util.Locale.ROOT)) {
            case "white" -> 0xFFE8F0F4;
            case "orange" -> 0xFFE79B48;
            case "magenta" -> 0xFFD65BC7;
            case "yellow" -> 0xFFFFD84D;
            case "lime" -> 0xFF8AE660;
            case "pink" -> 0xFFFF94BF;
            case "gray" -> 0xFF8997A4;
            case "light_gray" -> 0xFFBBC5CE;
            case "cyan" -> CYAN;
            case "purple" -> 0xFFAD83FF;
            case "blue" -> 0xFF568BFF;
            case "brown" -> 0xFFAA7854;
            case "green" -> 0xFF55C98A;
            case "red" -> 0xFFFF626C;
            case "black" -> 0xFF52616D;
            default -> CYAN;
        };
    }

    private static int accentColor(String value) {
        return switch (value) {
            case "blue" -> 0xFF568BFF;
            case "purple" -> 0xFFAD83FF;
            case "green" -> 0xFF55C98A;
            case "orange" -> 0xFFE79B48;
            case "pink" -> 0xFFFF94BF;
            default -> 0xFF4DEBFF;
        };
    }

    private static String normalizeTheme(String value) {
        if (value == null) return "midnight";
        return switch (value.toLowerCase(java.util.Locale.ROOT)) {
            case "graphite", "ocean" -> value.toLowerCase(java.util.Locale.ROOT);
            default -> "midnight";
        };
    }

    private static String normalizeAccent(String value) {
        if (value == null) return "cyan";
        return switch (value.toLowerCase(java.util.Locale.ROOT)) {
            case "blue", "purple", "green", "orange", "pink" -> value.toLowerCase(java.util.Locale.ROOT);
            default -> "cyan";
        };
    }

    private static int blend(int foreground, int background, double amount) {
        int a = clamp((int) Math.round(((foreground >>> 24) & 0xFF) * amount
                + ((background >>> 24) & 0xFF) * (1.0D - amount)));
        int r = clamp((int) Math.round(((foreground >>> 16) & 0xFF) * amount
                + ((background >>> 16) & 0xFF) * (1.0D - amount)));
        int g = clamp((int) Math.round(((foreground >>> 8) & 0xFF) * amount
                + ((background >>> 8) & 0xFF) * (1.0D - amount)));
        int b = clamp((int) Math.round((foreground & 0xFF) * amount
                + (background & 0xFF) * (1.0D - amount)));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }
}
