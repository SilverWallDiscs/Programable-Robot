package dev.silverwall.programmablerobot.client.robos;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Client-only RobOS presentation preferences; never stored in robot or computer files. */
public final class RobOSClientSettings {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_FILE =
            FabricLoader.getInstance().getConfigDir().resolve("programmable-robot-robos.json");

    private static boolean loaded;
    private static String theme = "midnight";
    private static String accent = "cyan";
    private static String windowDensity = "balanced";
    private static double uiScale = 1.0D;

    private RobOSClientSettings() {}

    public static synchronized void load() {
        if (loaded) return;
        loaded = true;
        if (Files.isRegularFile(CONFIG_FILE)) {
            try {
                Document document = GSON.fromJson(
                        JsonParser.parseString(Files.readString(CONFIG_FILE)), Document.class);
                if (document != null) {
                    theme = normalizeTheme(document.theme);
                    accent = normalizeAccent(document.accent);
                    windowDensity = normalizeDensity(document.windowDensity);
                    uiScale = normalizeScale(document.uiScale);
                }
            } catch (IOException | JsonParseException | IllegalStateException ignored) {
                resetValues();
            }
        }
        applyTheme();
    }

    public static synchronized String theme() {
        load();
        return theme;
    }

    public static synchronized String accent() {
        load();
        return accent;
    }

    public static synchronized String windowDensity() {
        load();
        return windowDensity;
    }

    public static synchronized double uiScale() {
        load();
        return uiScale;
    }

    public static synchronized double windowScale() {
        load();
        return switch (windowDensity) {
            case "compact" -> 0.88D;
            case "roomy" -> 1.12D;
            default -> 1.0D;
        };
    }

    public static synchronized void setTheme(String value) {
        load();
        theme = normalizeTheme(value);
        applyTheme();
        save();
    }

    public static synchronized void setAccent(String value) {
        load();
        accent = normalizeAccent(value);
        applyTheme();
        save();
    }

    public static synchronized void setWindowDensity(String value) {
        load();
        windowDensity = normalizeDensity(value);
        save();
    }

    public static synchronized void setUiScale(double value) {
        load();
        uiScale = normalizeScale(value);
        save();
    }

    public static synchronized void reset() {
        load();
        resetValues();
        applyTheme();
        save();
    }

    private static void applyTheme() {
        RobOSTheme.apply(theme, accent);
    }

    private static void resetValues() {
        theme = "midnight";
        accent = "cyan";
        windowDensity = "balanced";
        uiScale = 1.0D;
    }

    private static String normalizeTheme(String value) {
        if (value == null) return "midnight";
        return switch (value.toLowerCase(java.util.Locale.ROOT)) {
            case "graphite" -> "graphite";
            case "ocean" -> "ocean";
            default -> "midnight";
        };
    }

    private static String normalizeAccent(String value) {
        if (value == null) return "cyan";
        return switch (value.toLowerCase(java.util.Locale.ROOT)) {
            case "blue", "purple", "green", "orange", "pink", "cyan" -> value.toLowerCase(java.util.Locale.ROOT);
            default -> "cyan";
        };
    }

    private static String normalizeDensity(String value) {
        if (value == null) return "balanced";
        return switch (value.toLowerCase(java.util.Locale.ROOT)) {
            case "compact", "roomy" -> value.toLowerCase(java.util.Locale.ROOT);
            default -> "balanced";
        };
    }

    private static double normalizeScale(double value) {
        if (!Double.isFinite(value)) return 1.0D;
        double rounded = Math.round(value * 10.0D) / 10.0D;
        return Math.max(0.8D, Math.min(1.2D, rounded));
    }

    private static synchronized void save() {
        try {
            Files.createDirectories(CONFIG_FILE.getParent());
            Document document = new Document();
            document.theme = theme;
            document.accent = accent;
            document.windowDensity = windowDensity;
            document.uiScale = uiScale;
            Files.writeString(CONFIG_FILE, GSON.toJson(document));
        } catch (IOException ignored) {
            // RobOS remains usable with the in-memory preference for this session.
        }
    }

    private static final class Document {
        String theme = "midnight";
        String accent = "cyan";
        String windowDensity = "balanced";
        double uiScale = 1.0D;
    }
}
