package dev.silverwall.programmablerobot.flow.runtime;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** Per-robot, per-workflow breakpoint storage kept outside the .rflow document. */
public final class FlowDebugProfile {
    public static final String FILE_PATH = "config/debug.json";
    private static final int MAX_PROFILE_CHARS = 32_768;
    private static final int MAX_WORKFLOWS = 64;
    private static final Pattern SAFE_PATH = Pattern.compile("[A-Za-z0-9 _./-]{1,128}");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private FlowDebugProfile() {}

    public static Set<String> breakpointsFor(String source, String flowPath) {
        String path = safeFlowPath(flowPath);
        if (path == null || source == null || source.isBlank() || source.length() > MAX_PROFILE_CHARS) {
            return Set.of();
        }
        try {
            JsonElement rootElement = JsonParser.parseString(source);
            if (!rootElement.isJsonObject()) return Set.of();
            JsonObject root = rootElement.getAsJsonObject();
            JsonElement workflowsElement = root.get("breakpoints");
            if (workflowsElement == null || !workflowsElement.isJsonObject()) return Set.of();
            JsonObject workflows = workflowsElement.getAsJsonObject();
            JsonElement values = workflows.get(path);
            if (values == null || !values.isJsonArray()) return Set.of();

            TreeSet<String> result = new TreeSet<>();
            for (JsonElement value : values.getAsJsonArray()) {
                if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
                    String id = value.getAsString();
                    if (safeNodeId(id)) result.add(id);
                    if (result.size() >= FlowDebugSession.MAX_BREAKPOINTS) break;
                }
            }
            return Set.copyOf(result);
        } catch (RuntimeException ignored) {
            return Set.of();
        }
    }

    public static String updateBreakpoints(String source, String flowPath, Collection<String> requested) {
        String path = safeFlowPath(flowPath);
        if (path == null) throw new IllegalArgumentException("Invalid workflow path for debug profile.");

        JsonObject root = parseRoot(source);
        JsonObject workflows = root.has("breakpoints") && root.get("breakpoints").isJsonObject()
                ? root.getAsJsonObject("breakpoints") : new JsonObject();
        root.addProperty("version", 1);

        TreeSet<String> safeIds = new TreeSet<>();
        if (requested != null) {
            for (String id : requested) {
                if (safeNodeId(id)) safeIds.add(id);
                if (safeIds.size() >= FlowDebugSession.MAX_BREAKPOINTS) break;
            }
        }

        if (safeIds.isEmpty()) {
            workflows.remove(path);
        } else {
            JsonArray values = new JsonArray();
            safeIds.forEach(values::add);
            workflows.add(path, values);
        }

        if (workflows.size() > MAX_WORKFLOWS) {
            throw new IllegalArgumentException("Debug profile supports at most " + MAX_WORKFLOWS + " workflows.");
        }
        root.add("breakpoints", workflows);
        String serialized = GSON.toJson(root);
        if (serialized.length() > MAX_PROFILE_CHARS) {
            throw new IllegalArgumentException("Debug profile exceeds the 32 KiB size limit.");
        }
        return serialized;
    }

    public static Set<String> parseBreakpointList(String encoded) {
        if (encoded == null || encoded.isBlank()) return Set.of();
        TreeSet<String> result = new TreeSet<>();
        for (String raw : encoded.split("\\R")) {
            String id = raw.strip();
            if (safeNodeId(id)) result.add(id);
            if (result.size() >= FlowDebugSession.MAX_BREAKPOINTS) break;
        }
        return Set.copyOf(result);
    }

    public static String encodeBreakpointList(Collection<String> ids) {
        TreeSet<String> safe = new TreeSet<>();
        if (ids != null) {
            for (String id : ids) {
                if (safeNodeId(id)) safe.add(id);
                if (safe.size() >= FlowDebugSession.MAX_BREAKPOINTS) break;
            }
        }
        return String.join("\n", safe);
    }

    private static JsonObject parseRoot(String source) {
        if (source == null || source.isBlank() || source.length() > MAX_PROFILE_CHARS) {
            return new JsonObject();
        }
        try {
            JsonElement parsed = JsonParser.parseString(source);
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
        } catch (JsonParseException ignored) {
            return new JsonObject();
        }
    }

    private static String safeFlowPath(String path) {
        if (path == null || path.isBlank() || path.length() > 128
                || !SAFE_PATH.matcher(path).matches() || path.contains("..")
                || !path.toLowerCase(java.util.Locale.ROOT).endsWith(".rflow")) return null;
        return path;
    }

    private static boolean safeNodeId(String id) {
        return id != null && id.length() <= 96 && id.matches("[A-Za-z0-9_-]{1,96}");
    }
}
