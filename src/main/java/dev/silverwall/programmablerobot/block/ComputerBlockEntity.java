package dev.silverwall.programmablerobot.block;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.silverwall.programmablerobot.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ComputerBlockEntity extends BlockEntity {
    private static final Gson GSON = new Gson();
    private static final Type FILE_MAP_TYPE = new TypeToken<LinkedHashMap<String, String>>() {}.getType();
    private static final Type DIR_SET_TYPE = new TypeToken<LinkedHashSet<String>>() {}.getType();
    private static final int MAX_FILES = 64;
    private static final int MAX_FILE_LENGTH = 32_768;
    private static final int MAX_TOTAL_LENGTH = 262_144;

    public static final String DEFAULT_PROGRAM = """
            # Programmable Robot - robot/main.py
            print("Robot connected. System ready.")
            """;

    public static final String INFO_TEXT = """
            PROGRAMMABLE ROBOT // HELP
            ===========================
            ROBOT CONTROL
            move() / move("forward") / move("back") / move("left") / move("right")
            move("north") / move("south") / move("east") / move("west")
            look("north")     Turn horizontally to face north.
            look("north", -15) Face north and aim 15 degrees down; -90 down, +90 up.
            looking()         Block or living-entity ID along the sight ray (5 blocks).
            looking(3)        Block/entity ID up to three blocks along the sight ray.
            hit()              Attack the living entity in the sight ray (max reach 5).
            break_block()     Mine the block in the front sight ray with visible crack progress.
                               The held tool changes mining speed. Alias: mine().
            use()              Interact with the block in front.
            surround()         Python dictionary of adjacent blocks and five ahead.
            jump() / jump("east")  Physical jump; optional horizontal direction.
            coords()           Python dictionary with x, y and z.
            inv()              Python list of inventory contents.
            equip("minecraft:pickaxe")
            drop() / drop("minecraft:stone", 8)
            transfer("minecraft:stone", "r")     Move all matching chest items to robot.
            transfer("minecraft:stone", "r", 64) Move up to 64 from chest to robot.
            transfer("minecraft:stone", "s")     Move all matching robot items to chest.
            transfer("minecraft:stone", "s", 64) Move up to 64 from robot to chest.
            name("Rover") / name()
            print("Hello") / say("Hello")
            log("message")
            sleep(0.2)

            EXAMPLE: detect and mine a diamond ore block
                if looking() == "minecraft:diamond_ore":
                    break_block()
                else:
                    move("forward")

            FILES AND MODULES
            Create modules/utility.py, then import it from robot/main.py:
                import utility
                utility.startup()
            Files may be .py or .txt. info.txt and logs/latest.log are read-only.
            robot/main.py is protected and cannot be deleted.
            """;

    private final LinkedHashMap<String, String> files = new LinkedHashMap<>();
    private final LinkedHashSet<String> directories = new LinkedHashSet<>();
    private String logs = "Programmable Robot log started.\n";

    public ComputerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COMPUTER, pos, state);
        if (files.isEmpty()) {
            directories.add("robot");
            directories.add("modules");
            directories.add("config");
            directories.add("logs");
            files.put("robot/main.py", DEFAULT_PROGRAM);
            files.put("info.txt", INFO_TEXT);
            files.put("logs/latest.log", logs);
        }
    }

    public synchronized String getMainPy() {
        return files.getOrDefault("robot/main.py", DEFAULT_PROGRAM);
    }

    public synchronized String getLogs() {
        return files.getOrDefault("logs/latest.log", logs);
    }

    public synchronized Map<String, String> getFiles() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(files));
    }

    public synchronized void appendLog(String line) {
        String safe = line == null ? "" : line.substring(0, Math.min(line.length(), 2_000));
        logs = trimLog(getLogs() + safe + "\n", 30_000);
        files.put("logs/latest.log", logs);
        markChanged();
    }

    public synchronized void setMainPy(String source) {
        String safe = source == null ? "" : source.substring(0, Math.min(source.length(), MAX_FILE_LENGTH));
        files.put("robot/main.py", safe);
        markChanged();
    }

    public synchronized String readFile(String path) {
        String normalized = normalizePath(path);
        if (normalized == null) return null;
        if (normalized.equals("info.txt")) return INFO_TEXT;
        if (normalized.equals("logs/latest.log")) return getLogs();
        return files.get(normalized);
    }

    public synchronized boolean saveFile(String path, String content) {
        String normalized = normalizePath(path);
        if (!isEditable(normalized) || !files.containsKey(normalized) || content == null ||
                content.length() > MAX_FILE_LENGTH) return false;
        int total = totalFileLength() - files.get(normalized).length() + content.length();
        if (total > MAX_TOTAL_LENGTH) return false;
        files.put(normalized, content);
        if (normalized.equals("robot/main.py")) {
            files.put("robot/main.py", content);
        }
        markChanged();
        return true;
    }

    public synchronized boolean createFile(String path) {
        String normalized = normalizePath(path);
        if (!isEditable(normalized) || normalized.equals("robot/main.py") ||
                normalized.equals("info.txt") || normalized.equals("logs/latest.log") ||
                files.containsKey(normalized) || files.size() >= MAX_FILES) return false;
        String parent = parentOf(normalized);
        if (!parent.isEmpty() && !directories.contains(parent)) return false;
        files.put(normalized, "");
        markChanged();
        return true;
    }

    public synchronized boolean createDirectory(String path) {
        String normalized = normalizePath(path);
        if (normalized == null || normalized.isEmpty() || files.containsKey(normalized) ||
                directories.contains(normalized) || directories.size() >= MAX_FILES) return false;
        String parent = parentOf(normalized);
        if (!parent.isEmpty() && !directories.contains(parent)) return false;
        directories.add(normalized);
        markChanged();
        return true;
    }

    public synchronized boolean deletePath(String path) {
        String normalized = normalizePath(path);
        if (normalized == null || normalized.isEmpty() ||
                normalized.equals("robot/main.py") || normalized.equals("info.txt") ||
                normalized.equals("logs/latest.log")) return false;

        if (files.containsKey(normalized)) {
            files.remove(normalized);
            markChanged();
            return true;
        }
        if (!directories.contains(normalized)) return false;

        String prefix = normalized + "/";
        for (String file : files.keySet()) {
            if (file.startsWith(prefix) && (file.equals("robot/main.py") ||
                    file.equals("info.txt") || file.equals("logs/latest.log"))) return false;
        }
        files.keySet().removeIf(file -> file.startsWith(prefix));
        directories.removeIf(dir -> dir.equals(normalized) || dir.startsWith(prefix));
        markChanged();
        return true;
    }

    public synchronized String getExplorerEntries() {
        StringBuilder result = new StringBuilder();
        directories.stream().sorted().forEach(path -> result.append("D|").append(path).append('\n'));
        files.keySet().stream().sorted().forEach(path -> result.append("F|").append(path).append('\n'));
        return result.toString();
    }

    private boolean isEditable(String path) {
        return path != null && !path.equals("info.txt") && !path.equals("logs/latest.log") &&
                (path.endsWith(".py") || path.endsWith(".txt"));
    }

    private static String normalizePath(String path) {
        if (path == null || path.isBlank() || path.length() > 128 ||
                path.startsWith("/") || path.startsWith("\\") || path.contains("\\")) return null;
        String[] parts = path.split("/", -1);
        for (String part : parts) {
            if (part.isBlank() || part.equals(".") || part.equals("..") ||
                    !part.matches("[A-Za-z0-9 _.-]{1,40}")) return null;
        }
        String last = parts[parts.length - 1];
        if (!last.contains(".") && !directoriesLikePath(path)) return null;
        return String.join("/", parts);
    }

    private static boolean directoriesLikePath(String path) {
        return !path.substring(path.lastIndexOf('/') + 1).contains(".");
    }

    private static String parentOf(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }

    private int totalFileLength() {
        int total = 0;
        for (String value : files.values()) total += value.length();
        return total;
    }

    private static String trimLog(String value, int maxLength) {
        if (value.length() <= maxLength) return value;
        int start = value.length() - maxLength;
        int newline = value.indexOf('\n', start);
        return value.substring(newline >= 0 ? newline + 1 : start);
    }

    private void markChanged() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected synchronized void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putString("main_py", getMainPy());
        output.putString("robot_logs", getLogs());
        output.putString("computer_files_json", GSON.toJson(files));
        output.putString("computer_dirs_json", GSON.toJson(directories));
    }

    @Override
    protected synchronized void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        String legacyMain = input.getStringOr("main_py", DEFAULT_PROGRAM);
        String legacyLogs = input.getStringOr("robot_logs", "Programmable Robot log started.\n");
        files.clear();
        directories.clear();
        String fileJson = input.getStringOr("computer_files_json", "");
        String dirJson = input.getStringOr("computer_dirs_json", "");
        try {
            if (!fileJson.isBlank()) {
                Map<String, String> loaded = GSON.fromJson(fileJson, FILE_MAP_TYPE);
                if (loaded != null) loaded.forEach((path, value) -> {
                    String normalized = normalizePath(path);
                    if (normalized != null && value != null && value.length() <= MAX_FILE_LENGTH &&
                            files.size() < MAX_FILES) files.put(normalized, value);
                });
            }
        } catch (RuntimeException ignored) { }
        try {
            if (!dirJson.isBlank()) {
                Set<String> loaded = GSON.fromJson(dirJson, DIR_SET_TYPE);
                if (loaded != null) loaded.forEach(path -> {
                    String normalized = normalizePath(path);
                    if (normalized != null && directories.size() < MAX_FILES) directories.add(normalized);
                });
            }
        } catch (RuntimeException ignored) { }

        directories.add("robot");
        directories.add("modules");
        directories.add("config");
        directories.add("logs");
        files.putIfAbsent("robot/main.py", legacyMain);
        files.put("info.txt", INFO_TEXT);
        files.putIfAbsent("logs/latest.log", legacyLogs);
        logs = files.get("logs/latest.log");
    }
}
