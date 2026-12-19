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
import java.util.Collections;
import java.util.HashSet;
import java.util.WeakHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ComputerBlockEntity extends BlockEntity {
    private static final Map<ServerLevel, Set<BlockPos>> LOADED_COMPUTERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Gson GSON = new Gson();
    private static final Type FILE_MAP_TYPE = new TypeToken<LinkedHashMap<String, String>>() {}.getType();
    private static final Type DIR_SET_TYPE = new TypeToken<LinkedHashSet<String>>() {}.getType();

    public static final String DEFAULT_PROGRAM = """
            print("Robot online")
            """;

    public static final String INFO_TEXT = """
            §b+-------------------------------------------------------------------+
            §b|                       PROGRAMMABLE ROBOT                         |
            §7|                          COMPUTER GUIDE                          |
            §8+-------------------------------------------------------------------+

            §e[01] GETTING STARTED
            §f1. Place the COMPUTER block and right-click it to open the workspace.
            §f2. Place or summon a robot near the computer.
            §7   Command: §d/summon programmable_robot:robot
            §f3. A robot appears in the Explorer while it is within 3 blocks.
            §f4. Select its folder, open §amain.py§f, write code, then press §aRUN§f.

            §e[02] HOW THE WORKSPACE WORKS
            §aCOMPUTER/config/info.txt §7Built-in guide. Read-only; cannot be deleted.
            §aROBOT_NAME/main.py       §7Main Python program. SAVE, RUN and STOP.
            §aROBOT_NAME/modules/      §7Your own Python modules, imported by name.
            §aROBOT_NAME/config/       §7Store settings and other text files.
            §aROBOT_NAME/logs/latest.log §7Robot output, messages and errors.

            §fEach robot owns its own files. Its workspace follows the robot when it
            §fleaves the computer, and appears again when it comes back into range.
            §fUp to 24 nearby robots can be listed by one computer.

            §e[03] EXPLORER CONTROLS
            §aLEFT-CLICK §7Folder: expand or collapse. File: open it.
            §aRIGHT-CLICK §7Inside the file list: open the file/folder context menu.
            §aNEW FILE §7Create a Python (.py) file or a regular text file.
            §aNEW FOLDER §7Create a folder inside the selected robot workspace.
            §aDELETE §7Remove the selected item. Protected files cannot be deleted.
            §aSAVE §7Save the current file. Edits are also saved automatically.
            §aRUN §7Run the selected robot's main.py program.
            §aSTOP §7Request the running Python program to stop.

            §e[04] ROBOT MOVEMENT
            §amove() §7Walk forward one block in the direction the robot faces.
            §amove("north") §7Walk one block toward north (also south/east/west).
            §amove("left") / move("right") §7Move relative to the robot's facing.
            §awalk_force("forward") §7Request a forced step in the chosen direction.
            §alook("east") §7Turn to face north, south, east or west.
            §alook("north", -20) §7Aim up/down too: -90 down, +90 up.
            §ajump() / jump("east") §7Jump in place or toward a cardinal direction.
            §amove_to(x, y, z) §7Find a safe path to a target position on the same Y level.
            §afollow_path([(x, y, z), ...]) §7Follow a list of positions in order.
            §afix_position() §7Try to center the robot on the block below its feet.
            §awander(10) §7Wander for 10 seconds. Use wander() for unlimited wandering.
            §astop_wander() §7Stop wandering. §asit()§7 and §adance() §7play idle actions.

            §e[05] SEE AND INTERACT WITH THE WORLD
            §alooking() §7Read the block or living entity in the robot's line of sight.
            §alooking(12) §7Look farther; distance is clamped between 1 and 32 blocks.
            §adetect("front") §7Read the block ID next to the robot in that direction.
            §ainspect("front") §7Get detailed block data (position, hardness, light, etc.).
            §asurround() §7Inspect the six adjacent blocks and five blocks ahead.
            §acan_move("north") §7Check whether a safe step is possible in that direction.
            §ascan_entities(8) §7List nearby entities, names, positions and health.
            §abreak_block() §7Mine the block being looked at (up to 6 blocks away).
            §ause() §7Interact with the targeted block or entity using the hand item.
            §ause("bone_meal") §7Use that item from the hand or inventory on the target.
            §aplace_block() §7Place the block item currently held by the robot.
            §ahit() §7Attack the living entity in front (maximum reach: 5 blocks).

            §e[06] INVENTORY AND ITEMS
            §ainv() §7List the robot's occupied inventory slots.
            §ainv("minecraft:stone") §7Count matching items in inventory and hand.
            §ahas("minecraft:stone") §7Return True if the robot has at least one.
            §ahas_items() §7Return True if the hand or inventory is not empty.
            §aequip("iron_pickaxe") §7Swap a matching inventory stack into the hand.
            §adrop() §7Throw the entire stack currently held in the hand.
            §adrop("stone", 8) §7Drop up to 8 matching items from the robot.
            §atransfer("stone", "r") §7Move matching items from the chest in front in.
            §atransfer("stone", "s", 16) §7Move up to 16 matching items into that chest.
            §7Transfer direction: "r" = chest to robot; "s" = robot to chest.

            §e[07] FILES, MODULES AND DOWNLOADS
            §aread_file("config/settings.txt") §7Read a text file from this robot's files.
            §aimport my_module §7Load modules/my_module.py (or my_module.py).
            §awget("https://site/file.py", "main.py") §7Download a public HTTPS text file.
            §apastebin("PASTE_ID", "main.py") §7Download a Pastebin raw paste by ID or URL.
            §6Downloads accept public HTTPS text files up to 32 KB.
            §6Private/local network addresses and non-Pastebin hosts are blocked.

            §e[08] STATUS, NAME AND OUTPUT
            §abattery() §7Read the robot's current battery level.
            §aischarging() §7Check whether the robot is charging.
            §acoords() §7Get the robot's current x, y and z coordinates.
            §aname() §7Read the current robot name.
            §aname("Mochi") §7Rename the robot and its Explorer folder.
            §aprint("Hello") §7Write program output to this robot's latest.log.
            §alog("Task complete") §7Add an informational entry to latest.log.
            §asay("Hello!") §7Explicitly send a message to server chat.

            §e[09] PYTHON TIPS
            §fYou can use normal Python syntax: imports, variables, functions, if/else,
            §ffor/while loops, lists, dictionaries and other supported Python features.
            §fUse §asleep(0.2) §finside long loops. It pauses the script briefly so the
            §fserver stays responsive and the §aSTOP §fbutton can be processed.
            §fMost robot actions return True/False, a number, or useful text/data.

            §dEXAMPLE: A SMALL EXPLORATION ROUTINE
            §7name("Scout")
            §7print("Starting patrol")
            §7for step in range(3):
            §7    print("Step", step)
            §7    move("forward")
            §7    sleep(0.2)
            §7look("north")
            §7print("I can see:", looking())

            §8+-------------------------------------------------------------------+
            §7TIP: Open each robot's logs/latest.log to review print output and errors.
            """;

    // Files from older versions lived on the computer. Keep them only until
    // the first nearby robot can receive them, then the computer stays config-only.
    private final LinkedHashMap<String, String> legacyProgramFiles = new LinkedHashMap<>();
    private final LinkedHashSet<String> legacyProgramDirectories = new LinkedHashSet<>();
    private boolean legacyMigrationPending;

    public ComputerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COMPUTER, pos, state);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel serverLevel) {
            synchronized (LOADED_COMPUTERS) {
                LOADED_COMPUTERS.computeIfAbsent(serverLevel, ignored -> new HashSet<>())
                        .add(worldPosition.immutable());
            }
        }
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel serverLevel) {
            synchronized (LOADED_COMPUTERS) {
                Set<BlockPos> positions = LOADED_COMPUTERS.get(serverLevel);
                if (positions != null) {
                    positions.remove(worldPosition);
                    if (positions.isEmpty()) LOADED_COMPUTERS.remove(serverLevel);
                }
            }
        }
        super.setRemoved();
    }

    public static Set<BlockPos> getLoadedComputerPositions(ServerLevel level) {
        synchronized (LOADED_COMPUTERS) {
            Set<BlockPos> positions = LOADED_COMPUTERS.get(level);
            return positions == null ? Set.of() : Set.copyOf(positions);
        }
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
                        RobotEntity.class, new AABB(worldPosition).inflate(35.0D),
                        robot -> robot.isAlive() && robot.position().distanceToSqr(center)
                                <= (robot.hasUpgrade(dev.silverwall.programmablerobot.upgrade.RobotUpgrade.ANTENNA)
                                    ? 35.0D * 35.0D : 3.0D * 3.0D))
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
