package dev.silverwall.programmablerobot.block;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;

import java.lang.reflect.Type;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ComputerBlockEntity extends BlockEntity {
    private static final Gson GSON = new Gson();
    private static final Type FILE_MAP_TYPE = new TypeToken<LinkedHashMap<String, String>>() {}.getType();
    private static final Type DIR_SET_TYPE = new TypeToken<LinkedHashSet<String>>() {}.getType();

    public static final String DEFAULT_PROGRAM = """
            print("Robot online")
            """;

    public static final String INFO_TEXT = """
            PROGRAMMABLE ROBOT  /  COMPUTER GUIDE
            ======================================

            COMPUTER
            --------
            The computer stores only its own config/info.txt.
            Every nearby robot has an independent folder and program.
            Robots appear here while they are within 3 blocks of this computer.

            ROBOT PYTHON COMMANDS
            --------------------
            MOVEMENT
              move()                         Move forward one block.
              move("north")                  Move in a world direction.
              look("east")                   Face a direction.
              jump()                         Jump.
              fix_position()                 Center on the current block.

            WORLD
              looking()                      Get the block/entity in front.
              surround()                     Inspect nearby blocks.
              break_block()                  Mine the block in front.
              place_block()                  Place the block in its hand.
              use()                          Use the held item on the target.
              use("bone_meal")               Use an item from inventory on target.
              hit()                          Attack the living target.

            INVENTORY
              inv()                          List every occupied slot.
              inv("minecraft:stone")         Count all matching items (including hand).
              has("minecraft:stone")         True when the robot has the item.
              has_items()                    True when inventory/hand is not empty.
              equip("iron_pickaxe")          Move an item into the robot hand.
              drop()                         Throw the held stack in the facing direction.
              drop("stone", 8)               Throw up to 8 matching items.
              transfer("stone", "r")         Move matching items from a chest to the robot.
              transfer("stone", "s")         Move matching items from robot to chest.

            FILES AND DOWNLOADS
            ------------------
              read_file("config/settings.txt")
              wget("https://example.com/main.py", "main.py")
              pastebin("PASTE_ID", "main.py")
              name("Mochi")                  Rename the robot's folder.

            LOGS
            ----
              print("message")               Write to this robot's logs/latest.log.
              log("message")                 Write an informational log entry.
              say("message")                 Explicitly send a message to chat.

            Each robot keeps its code, folders, inventory and logs when it leaves
            the computer's 3-block range. Reconnect it to see the same files again.
            """;

    // Files from older versions lived on the computer. Keep them only until
    // the first nearby robot can receive them, then the computer stays config-only.
    private final LinkedHashMap<String, String> legacyProgramFiles = new LinkedHashMap<>();
    private final LinkedHashSet<String> legacyProgramDirectories = new LinkedHashSet<>();
    private boolean legacyMigrationPending;

    public ComputerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COMPUTER, pos, state);
    }

    public synchronized String readFile(String path) {
        return "config/info.txt".equals(path) ? INFO_TEXT : null;
    }

    public synchronized String getExplorerEntries() {
        return "D|config\nF|config/info.txt\n";
    }

    public synchronized String getExplorerEntries(ServerLevel level) {
        StringBuilder entries = new StringBuilder(getExplorerEntries());
        Vec3 center = Vec3.atCenterOf(worldPosition);
        List<RobotEntity> nearby = level.getEntitiesOfClass(
                        RobotEntity.class, new AABB(worldPosition).inflate(3.0D),
                        robot -> robot.isAlive() && robot.position().distanceToSqr(center) <= 9.0D)
                .stream()
                .sorted(Comparator.comparing(RobotEntity::getRobotName, String.CASE_INSENSITIVE_ORDER))
                .limit(24)
                .toList();

        for (RobotEntity robot : nearby) {
            String root = "@" + robot.getUUID();
            String robotEntries = robot.getProgramExplorerEntries(root);
            if (entries.length() + robotEntries.length() + root.length() + robot.getRobotName().length() + 10 > 7_900) break;
            entries.append("D|").append(root).append('|').append(robot.getRobotName()).append('\n');
            entries.append(robotEntries);
        }
        return entries.toString();
    }

    public synchronized void migrateLegacyProgramTo(RobotEntity robot) {
        if (!legacyMigrationPending || robot == null || robot.hasCustomProgramData()) return;
        robot.importProgramData(legacyProgramFiles, legacyProgramDirectories);
        legacyProgramFiles.clear();
        legacyProgramDirectories.clear();
        legacyMigrationPending = false;
        setChanged();
    }

    private static String trim(String value, int max) {
        if (value == null) return "";
        return value.substring(0, Math.min(value.length(), max));
    }

    @Override
    protected synchronized void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putBoolean("legacy_program_pending", legacyMigrationPending);
        if (legacyMigrationPending) {
            output.putString("legacy_program_files", GSON.toJson(legacyProgramFiles));
            output.putString("legacy_program_directories", GSON.toJson(legacyProgramDirectories));
        }
    }

    @Override
    protected synchronized void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        legacyProgramFiles.clear();
        legacyProgramDirectories.clear();

        String legacyFiles = input.getStringOr("legacy_program_files", "");
        String legacyDirs = input.getStringOr("legacy_program_directories", "");
        try {
            if (!legacyFiles.isBlank()) {
                Map<String, String> loaded = GSON.fromJson(legacyFiles, FILE_MAP_TYPE);
                if (loaded != null) loaded.forEach((path, value) -> {
                    if (path != null && value != null && value.length() <= 32_768 &&
                            !path.equals("info.txt") && !path.equals("config/info.txt")) {
                        legacyProgramFiles.put(path, value);
                    }
                });
            }
        } catch (RuntimeException ignored) { }
        try {
            if (!legacyDirs.isBlank()) {
                Set<String> loaded = GSON.fromJson(legacyDirs, DIR_SET_TYPE);
                if (loaded != null) legacyProgramDirectories.addAll(loaded);
            }
        } catch (RuntimeException ignored) { }

        // Read the old computer file-system format so existing worlds do not
        // lose programs when upgraded to robot-owned storage.
        String oldFiles = input.getStringOr("computer_files_json", "");
        try {
            if (!oldFiles.isBlank()) {
                Map<String, String> loaded = GSON.fromJson(oldFiles, FILE_MAP_TYPE);
                if (loaded != null) loaded.forEach((path, value) -> {
                    if (path != null && value != null && value.length() <= 32_768 &&
                            !path.equals("info.txt") && !path.equals("logs/latest.log")) {
                        legacyProgramFiles.putIfAbsent(path, value);
                    }
                });
            }
        } catch (RuntimeException ignored) { }

        String oldDirectories = input.getStringOr("computer_dirs_json", "");
        try {
            if (!oldDirectories.isBlank()) {
                Set<String> loaded = GSON.fromJson(oldDirectories, DIR_SET_TYPE);
                if (loaded != null) legacyProgramDirectories.addAll(loaded);
            }
        } catch (RuntimeException ignored) { }

        String oldMain = input.getStringOr("main_py", DEFAULT_PROGRAM);
        if (!oldMain.equals(DEFAULT_PROGRAM)) legacyProgramFiles.putIfAbsent("robot/main.py", oldMain);
        String oldLogs = input.getStringOr("robot_logs", "");
        if (!oldLogs.isBlank()) legacyProgramFiles.putIfAbsent("logs/latest.log", trim(oldLogs, 30_000));
        legacyProgramDirectories.remove("config");
        legacyProgramDirectories.remove("logs");

        legacyMigrationPending = input.getBooleanOr("legacy_program_pending", false) ||
                !legacyProgramFiles.isEmpty();
    }
}
