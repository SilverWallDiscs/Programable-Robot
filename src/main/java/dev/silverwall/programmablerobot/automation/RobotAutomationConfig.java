package dev.silverwall.programmablerobot.automation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.Locale;
import java.util.regex.Pattern;

/** Strict JSON parsing and bounded values for per-robot automation. */
public record RobotAutomationConfig(
        boolean enabled,
        boolean onStartup,
        int intervalSeconds,
        int lowBatteryPercent,
        boolean onChargingStart,
        boolean onChargingStop,
        RedstoneMode redstoneMode,
        String sensorEntityId,
        String sensorBlockId,
        int sensorRadius,
        int sensorIntervalSeconds,
        SensorMode sensorMode,
        int cooldownSeconds,
        int maxRunsPerHour
) {
    public static final String FILE_PATH = "config/automation.json";
    public static final String DEFAULT_JSON = """
            {
              "version": 1,
              "enabled": false,
              "on_startup": false,
              "interval_seconds": 0,
              "low_battery_percent": 0,
              "on_charging_start": false,
              "on_charging_stop": false,
              "redstone": "off",
              "sensor": {
                "interval_seconds": 5,
                "radius": 4,
                "entity_id": "",
                "block_id": "",
                "mode": "enter"
              },
              "cooldown_seconds": 10,
              "max_runs_per_hour": 12
            }
            """;

    private static final Pattern RESOURCE_ID =
            Pattern.compile("[a-z0-9_.-]+:[a-z0-9_/.-]+");

    public enum RedstoneMode { OFF, RISING, FALLING }
    public enum SensorMode { ENTER, EXIT }

    public static RobotAutomationConfig defaults() {
        return parse(DEFAULT_JSON);
    }

    public static RobotAutomationConfig parse(String source) {
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("Automation configuration is empty.");
        }

        final JsonObject root;
        try {
            JsonElement parsed = JsonParser.parseString(source);
            if (parsed == null || !parsed.isJsonObject()) {
                throw new IllegalArgumentException("Automation configuration must be a JSON object.");
            }
            root = parsed.getAsJsonObject();
        } catch (JsonParseException exception) {
            throw new IllegalArgumentException("Invalid JSON in config/automation.json: "
                    + safeMessage(exception.getMessage()), exception);
        }

        JsonObject sensor = object(root, "sensor");
        return new RobotAutomationConfig(
                bool(root, "enabled", false),
                bool(root, "on_startup", false),
                boundedInt(root, "interval_seconds", 0, 0, 86_400),
                boundedInt(root, "low_battery_percent", 0, 0, 100),
                bool(root, "on_charging_start", false),
                bool(root, "on_charging_stop", false),
                enumValue(root, "redstone", RedstoneMode.class, RedstoneMode.OFF),
                resourceId(string(sensor, "entity_id", "")),
                resourceId(string(sensor, "block_id", "")),
                boundedInt(sensor, "radius", 4, 1, 8),
                boundedInt(sensor, "interval_seconds", 5, 5, 300),
                enumValue(sensor, "mode", SensorMode.class, SensorMode.ENTER),
                boundedInt(root, "cooldown_seconds", 10, 1, 3_600),
                boundedInt(root, "max_runs_per_hour", 12, 1, 60)
        );
    }

    public boolean hasSensorCondition() {
        return !sensorEntityId.isEmpty() || !sensorBlockId.isEmpty();
    }

    public String sensorConfigurationKey() {
        return sensorEntityId + "|" + sensorBlockId + "|" + sensorRadius + "|"
                + sensorIntervalSeconds + "|" + sensorMode.name();
    }

    public static boolean shouldFireRedstone(RedstoneMode mode, boolean previous, boolean current) {
        return mode == RedstoneMode.RISING && !previous && current
                || mode == RedstoneMode.FALLING && previous && !current;
    }

    public static boolean shouldFireSensor(SensorMode mode, boolean previous, boolean current) {
        return mode == SensorMode.ENTER && !previous && current
                || mode == SensorMode.EXIT && previous && !current;
    }

    private static JsonObject object(JsonObject parent, String key) {
        JsonElement value = parent.get(key);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : new JsonObject();
    }

    private static boolean bool(JsonObject parent, String key, boolean fallback) {
        JsonElement value = parent.get(key);
        try {
            return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()
                    ? value.getAsBoolean() : fallback;
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static int boundedInt(JsonObject parent, String key, int fallback, int minimum, int maximum) {
        JsonElement value = parent.get(key);
        try {
            if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return fallback;
            return Math.max(minimum, Math.min(maximum, value.getAsInt()));
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static String string(JsonObject parent, String key, String fallback) {
        JsonElement value = parent.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) return fallback;
        return value.getAsString().strip();
    }

    private static String resourceId(String value) {
        String safe = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
        return safe.length() <= 128 && RESOURCE_ID.matcher(safe).matches() ? safe : "";
    }

    private static <T extends Enum<T>> T enumValue(JsonObject parent, String key, Class<T> type, T fallback) {
        String value = string(parent, key, "").toUpperCase(Locale.ROOT);
        if (value.isBlank()) return fallback;
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    private static String safeMessage(String value) {
        if (value == null || value.isBlank()) return "malformed JSON";
        String safe = value.replace('\r', ' ').replace('\n', ' ');
        return safe.substring(0, Math.min(180, safe.length()));
    }
}
