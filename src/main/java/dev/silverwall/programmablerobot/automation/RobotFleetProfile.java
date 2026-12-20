package dev.silverwall.programmablerobot.automation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.Gson;
import dev.silverwall.programmablerobot.upgrade.RobotUpgrade;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Bounded, versioned configuration stored on a RobOS computer. */
public final class RobotFleetProfile {
    public static final int MAX_JSON_CHARS = 24_576;
    public static final int MAX_DELIVERED_TASKS = 64;
    public static final int MAX_GROUPS = 16;
    public static final int MAX_ROLES = 16;
    public static final int MAX_ROBOTS_PER_GROUP = 24;
    public static final String EMPTY_JSON = "{\"version\":1,\"groups\":[],\"roles\":[]}";

    private static final Gson GSON = new Gson();
    private static final Set<String> UPGRADE_IDS = java.util.Arrays.stream(RobotUpgrade.values())
            .map(RobotUpgrade::id).collect(java.util.stream.Collectors.toUnmodifiableSet());

    public record Group(String name, List<String> robotIds) {
        public Group {
            name = validateName(name);
            robotIds = robotIds == null ? List.of() : List.copyOf(robotIds);
        }
    }

    public record Role(String name, int minimumBatteryPercent,
                       List<String> requiredUpgrades, boolean requireIdle) {
        public Role {
            name = validateName(name);
            if (minimumBatteryPercent < 0 || minimumBatteryPercent > 100) {
                throw new IllegalArgumentException("Minimum battery must be between 0 and 100.");
            }
            requiredUpgrades = requiredUpgrades == null ? List.of() : List.copyOf(requiredUpgrades);
        }
    }

    public record Profile(List<Group> groups, List<Role> roles, List<String> deliveredTasks) {
        public Profile {
            groups = groups == null ? List.of() : List.copyOf(groups);
            roles = roles == null ? List.of() : List.copyOf(roles);
            deliveredTasks = deliveredTasks == null ? List.of() : List.copyOf(deliveredTasks);
        }
        public Profile(List<Group> groups, List<Role> roles) {
            this(groups, roles, List.of());
        }
    }

    private RobotFleetProfile() {}

    public static Profile empty() {
        return new Profile(List.of(), List.of());
    }

    public static Profile parse(String raw) {
        if (raw == null || raw.isBlank()) return empty();
        if (raw.length() > MAX_JSON_CHARS) throw new IllegalArgumentException("Fleet profile is too large.");
        JsonElement parsed = JsonParser.parseString(raw);
        if (!parsed.isJsonObject()) throw new IllegalArgumentException("Fleet profile must be a JSON object.");
        JsonObject root = parsed.getAsJsonObject();
        if (root.has("version") && root.get("version").getAsInt() != 1) {
            throw new IllegalArgumentException("Unsupported fleet profile version.");
        }

        List<Group> groups = new ArrayList<>();
        Set<String> groupNames = new LinkedHashSet<>();
        JsonArray groupArray = root.has("groups") && root.get("groups").isJsonArray()
                ? root.getAsJsonArray("groups") : new JsonArray();
        for (JsonElement element : groupArray) {
            if (!element.isJsonObject() || groups.size() >= MAX_GROUPS) continue;
            JsonObject object = element.getAsJsonObject();
            String name = safeString(object, "name");
            if (name.isBlank()) continue;
            String key = name.toLowerCase(Locale.ROOT);
            if (!groupNames.add(key)) continue;
            LinkedHashSet<String> ids = new LinkedHashSet<>();
            JsonArray members = object.has("robots") && object.get("robots").isJsonArray()
                    ? object.getAsJsonArray("robots") : new JsonArray();
            for (JsonElement member : members) {
                if (!member.isJsonPrimitive() || !member.getAsJsonPrimitive().isString()) continue;
                try {
                    ids.add(UUID.fromString(member.getAsString()).toString());
                } catch (IllegalArgumentException ignored) { }
                if (ids.size() >= MAX_ROBOTS_PER_GROUP) break;
            }
            groups.add(new Group(name, List.copyOf(ids)));
        }

        List<String> deliveredTasks = new ArrayList<>();
        JsonArray deliveryArray = root.has("deliveredTasks") && root.get("deliveredTasks").isJsonArray()
                ? root.getAsJsonArray("deliveredTasks") : new JsonArray();
        for (JsonElement element : deliveryArray) {
            if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) continue;
            String key = element.getAsString();
            if (key.matches("[0-9a-fA-F-]{36}/[0-9a-fA-F-]{36}")) deliveredTasks.add(key);
            if (deliveredTasks.size() >= MAX_DELIVERED_TASKS) break;
        }

        List<Role> roles = new ArrayList<>();
        Set<String> roleNames = new LinkedHashSet<>();
        JsonArray roleArray = root.has("roles") && root.get("roles").isJsonArray()
                ? root.getAsJsonArray("roles") : new JsonArray();
        for (JsonElement element : roleArray) {
            if (!element.isJsonObject() || roles.size() >= MAX_ROLES) continue;
            JsonObject object = element.getAsJsonObject();
            String name = safeString(object, "name");
            if (name.isBlank()) continue;
            String key = name.toLowerCase(Locale.ROOT);
            if (!roleNames.add(key)) continue;
            int battery = safeInt(object, "minimumBattery", 0);
            if (battery < 0 || battery > 100) continue;
            LinkedHashSet<String> upgrades = new LinkedHashSet<>();
            JsonArray required = object.has("requiredUpgrades") && object.get("requiredUpgrades").isJsonArray()
                    ? object.getAsJsonArray("requiredUpgrades") : new JsonArray();
            for (JsonElement upgrade : required) {
                if (!upgrade.isJsonPrimitive() || !upgrade.getAsJsonPrimitive().isString()) continue;
                String id = upgrade.getAsString().toLowerCase(Locale.ROOT);
                if (UPGRADE_IDS.contains(id)) upgrades.add(id);
                if (upgrades.size() >= 6) break;
            }
            roles.add(new Role(name, battery, List.copyOf(upgrades),
                    !object.has("requireIdle") || safeBoolean(object, "requireIdle", true)));
        }
        return new Profile(groups, roles, deliveredTasks);
    }

    public static String saveGroup(String raw, String name, List<UUID> robotIds) {
        String safeName = validateName(name);
        Profile profile = parse(raw);
        LinkedHashMap<String, Group> groups = new LinkedHashMap<>();
        for (Group group : profile.groups()) groups.put(group.name().toLowerCase(Locale.ROOT), group);
        String key = safeName.toLowerCase(Locale.ROOT);
        if (!groups.containsKey(key) && groups.size() >= MAX_GROUPS) {
            throw new IllegalArgumentException("The fleet already has the maximum of 16 groups.");
        }
        LinkedHashSet<String> members = new LinkedHashSet<>();
        if (robotIds != null) {
            for (UUID id : robotIds) {
                if (id != null) members.add(id.toString());
                if (members.size() >= MAX_ROBOTS_PER_GROUP) break;
            }
        }
        groups.put(key, new Group(safeName, List.copyOf(members)));
        return serialize(new Profile(List.copyOf(groups.values()), profile.roles(), profile.deliveredTasks()));
    }

    public static String deleteGroup(String raw, String name) {
        String key = validateName(name).toLowerCase(Locale.ROOT);
        Profile profile = parse(raw);
        List<Group> groups = profile.groups().stream()
                .filter(group -> !group.name().equalsIgnoreCase(key)).toList();
        return serialize(new Profile(groups, profile.roles(), profile.deliveredTasks()));
    }

    public static String saveRole(String raw, String name, int minimumBatteryPercent,
                                  List<String> requiredUpgrades, boolean requireIdle) {
        String safeName = validateName(name);
        if (minimumBatteryPercent < 0 || minimumBatteryPercent > 100) {
            throw new IllegalArgumentException("Minimum battery must be between 0 and 100.");
        }
        LinkedHashSet<String> upgrades = new LinkedHashSet<>();
        if (requiredUpgrades != null) {
            for (String rawId : requiredUpgrades) {
                if (rawId == null || rawId.isBlank()) continue;
                String id = rawId.strip().toLowerCase(Locale.ROOT);
                if (!UPGRADE_IDS.contains(id)) throw new IllegalArgumentException("Unknown robot upgrade: " + id);
                upgrades.add(id);
                if (upgrades.size() > 6) throw new IllegalArgumentException("A role can require at most six upgrades.");
            }
        }
        Profile profile = parse(raw);
        LinkedHashMap<String, Role> roles = new LinkedHashMap<>();
        for (Role role : profile.roles()) roles.put(role.name().toLowerCase(Locale.ROOT), role);
        String key = safeName.toLowerCase(Locale.ROOT);
        if (!roles.containsKey(key) && roles.size() >= MAX_ROLES) {
            throw new IllegalArgumentException("The fleet already has the maximum of 16 roles.");
        }
        roles.put(key, new Role(safeName, minimumBatteryPercent, List.copyOf(upgrades), requireIdle));
        return serialize(new Profile(profile.groups(), List.copyOf(roles.values()), profile.deliveredTasks()));
    }

    public static String deleteRole(String raw, String name) {
        String key = validateName(name).toLowerCase(Locale.ROOT);
        Profile profile = parse(raw);
        List<Role> roles = profile.roles().stream()
                .filter(role -> !role.name().equalsIgnoreCase(key)).toList();
        return serialize(new Profile(profile.groups(), roles, profile.deliveredTasks()));
    }

    /** Persistent at-most-once delivery marker, scoped to one computer and robot. */
    public static boolean wasTaskDelivered(String raw, UUID requestId, UUID robotId) {
        if (requestId == null || robotId == null) return false;
        return parse(raw).deliveredTasks().contains(deliveryKey(requestId, robotId));
    }

    /** Records an assignment before runtime admission so a repeated packet cannot launch it twice. */
    public static String recordTaskDelivery(String raw, UUID requestId, UUID robotId) {
        if (requestId == null || robotId == null) {
            throw new IllegalArgumentException("A task delivery requires request and robot UUIDs.");
        }
        Profile profile = parse(raw);
        String key = deliveryKey(requestId, robotId);
        if (profile.deliveredTasks().contains(key)) return serialize(profile);
        List<String> deliveries = new ArrayList<>(profile.deliveredTasks());
        deliveries.add(key);
        if (deliveries.size() > MAX_DELIVERED_TASKS) {
            deliveries = new ArrayList<>(deliveries.subList(deliveries.size() - MAX_DELIVERED_TASKS, deliveries.size()));
        }
        return serialize(new Profile(profile.groups(), profile.roles(), deliveries));
    }

    /**
     * Restores the profile snapshot from immediately before a task-delivery marker was written.
     * Callers use this only in the same server-thread operation when runtime admission fails.
     */
    public static String rollbackTaskDelivery(String committedRaw, String previousRaw,
                                              UUID requestId, UUID robotId) {
        if (requestId == null || robotId == null) return serialize(parse(committedRaw));
        Profile committed = parse(committedRaw);
        if (!committed.deliveredTasks().contains(deliveryKey(requestId, robotId))) {
            return serialize(committed);
        }
        return serialize(parse(previousRaw));
    }

    private static String deliveryKey(UUID requestId, UUID robotId) {
        return requestId + "/" + robotId;
    }

    public static Group findGroup(Profile profile, String name) {
        if (profile == null || name == null) return null;
        return profile.groups().stream().filter(group -> group.name().equalsIgnoreCase(name))
                .findFirst().orElse(null);
    }

    public static Role findRole(Profile profile, String name) {
        if (profile == null || name == null) return null;
        return profile.roles().stream().filter(role -> role.name().equalsIgnoreCase(name))
                .findFirst().orElse(null);
    }

    public static String serialize(Profile profile) {
        Profile safe = profile == null ? empty() : profile;
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        JsonArray groups = new JsonArray();
        for (Group group : safe.groups()) {
            JsonObject object = new JsonObject();
            object.addProperty("name", validateName(group.name()));
            JsonArray members = new JsonArray();
            for (String id : group.robotIds()) {
                try { members.add(UUID.fromString(id).toString()); }
                catch (RuntimeException ignored) { }
                if (members.size() >= MAX_ROBOTS_PER_GROUP) break;
            }
            object.add("robots", members);
            groups.add(object);
            if (groups.size() >= MAX_GROUPS) break;
        }
        JsonArray delivered = new JsonArray();
        int deliveryStart = Math.max(0, safe.deliveredTasks().size() - MAX_DELIVERED_TASKS);
        for (int i = deliveryStart; i < safe.deliveredTasks().size(); i++) {
            delivered.add(safe.deliveredTasks().get(i));
        }
        root.add("deliveredTasks", delivered);

        JsonArray roles = new JsonArray();
        for (Role role : safe.roles()) {
            JsonObject object = new JsonObject();
            object.addProperty("name", validateName(role.name()));
            object.addProperty("minimumBattery", Math.max(0, Math.min(100, role.minimumBatteryPercent())));
            JsonArray required = new JsonArray();
            for (String id : role.requiredUpgrades()) {
                if (UPGRADE_IDS.contains(id)) required.add(id);
                if (required.size() >= 6) break;
            }
            object.add("requiredUpgrades", required);
            object.addProperty("requireIdle", role.requireIdle());
            roles.add(object);
            if (roles.size() >= MAX_ROLES) break;
        }
        root.add("groups", groups);
        root.add("roles", roles);
        String encoded = GSON.toJson(root);
        if (encoded.length() > MAX_JSON_CHARS) throw new IllegalArgumentException("Fleet profile exceeds its storage limit.");
        return encoded;
    }

    private static String validateName(String raw) {
        String name = raw == null ? "" : raw.strip();
        if (!name.matches("[A-Za-z0-9 _.-]{1,32}") || name.equals(".") || name.equals("..")) {
            throw new IllegalArgumentException("Names must use 1–32 letters, numbers, spaces, dots, underscores or hyphens.");
        }
        return name;
    }

    private static String safeString(JsonObject object, String key) {
        try { return validateName(object.get(key).getAsString()); }
        catch (RuntimeException ignored) { return ""; }
    }

    private static int safeInt(JsonObject object, String key, int fallback) {
        try { return object.get(key).getAsInt(); }
        catch (RuntimeException ignored) { return fallback; }
    }

    private static boolean safeBoolean(JsonObject object, String key, boolean fallback) {
        try { return object.get(key).getAsBoolean(); }
        catch (RuntimeException ignored) { return fallback; }
    }
}
