package dev.silverwall.programmablerobot.block;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.automation.RobotFleetProfile;
import dev.silverwall.programmablerobot.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.Collections;
import java.util.HashSet;
import java.util.WeakHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ComputerBlockEntity extends BlockEntity {
    private static final Map<ServerLevel, Set<BlockPos>> LOADED_COMPUTERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Gson GSON = new Gson();
    private static final Type FILE_MAP_TYPE = new TypeToken<LinkedHashMap<String, String>>() {}.getType();
    private static final Type DIR_SET_TYPE = new TypeToken<LinkedHashSet<String>>() {}.getType();
    private static final List<String> HELP_DIRECTORIES = List.of(
            "help",
            "help/commands",
            "help/examples",
            "help/tutorials"
    );
    private static final List<String> HELP_FILES = List.of(
            "help/info.rtf",
            "help/upgrades.rtf",
            "help/examples.rtf",
            "help/tutorial.rtf",
            "help/commands/movement.rtf",
            "help/commands/perception.rtf",
            "help/commands/world_actions.rtf",
            "help/commands/inventory.rtf",
            "help/commands/files_and_output.rtf",
            "help/commands/automation_and_status.rtf",
            "help/commands/upgrade_tools.rtf",
            "help/examples/01_patrol.rtf",
            "help/examples/02_mining.rtf",
            "help/examples/03_farming.rtf",
            "help/examples/04_storage.rtf",
            "help/examples/05_scanner.rtf",
            "help/examples/06_network.rtf",
            "help/examples/07_return_home.rtf",
            "help/tutorials/01_first_program.rtf",
            "help/tutorials/02_move_and_turn.rtf",
            "help/tutorials/03_sensing.rtf",
            "help/tutorials/04_mining_using.rtf",
            "help/tutorials/05_inventory_chests.rtf",
            "help/tutorials/06_modules_files.rtf",
            "help/tutorials/07_upgrade_walkthrough.rtf",
            "help/tutorials/08_safe_long_running.rtf",
            "help/tutorials/09_jetpack_remote_control.rtf"
    );

    public static final String DEFAULT_PROGRAM = """
            print("Robot online")
            """;


    // Files from older versions lived on the computer. Keep them only until
    // the first nearby robot can receive them, then the computer stays help-only.
    private final LinkedHashMap<String, String> legacyProgramFiles = new LinkedHashMap<>();
    private final LinkedHashSet<String> legacyProgramDirectories = new LinkedHashSet<>();
    private boolean legacyMigrationPending;
    private String fleetProfileJson = RobotFleetProfile.EMPTY_JSON;
    private final ComputerDesktopFileSystem desktopFileSystem = new ComputerDesktopFileSystem();

    public ComputerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COMPUTER, pos, state);
    }

    public static void registerLoadedComputer(ServerLevel level, BlockPos pos) {
        synchronized (LOADED_COMPUTERS) {
            LOADED_COMPUTERS.computeIfAbsent(level, ignored -> new HashSet<>()).add(pos.immutable());
        }
    }

    public static void unregisterLoadedComputer(ServerLevel level, BlockPos pos) {
        synchronized (LOADED_COMPUTERS) {
            Set<BlockPos> positions = LOADED_COMPUTERS.get(level);
            if (positions != null) {
                positions.remove(pos);
                if (positions.isEmpty()) LOADED_COMPUTERS.remove(level);
            }
        }
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel serverLevel) unregisterLoadedComputer(serverLevel, worldPosition);
        super.setRemoved();
    }

    public static Set<BlockPos> getLoadedComputerPositions(ServerLevel level) {
        synchronized (LOADED_COMPUTERS) {
            Set<BlockPos> positions = LOADED_COMPUTERS.get(level);
            return positions == null ? Set.of() : Set.copyOf(positions);
        }
    }

    public synchronized String readFile(String path) {
        if (path == null || !HELP_FILES.contains(path)) return null;
        String resourcePath = "/assets/programmable_robot/computer/" + path;
        try (InputStream input = ComputerBlockEntity.class.getResourceAsStream(resourcePath)) {
            return input == null ? null : new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            return null;
        }
    }

    public synchronized String getExplorerEntries() {
        StringBuilder entries = new StringBuilder();
        for (String directory : HELP_DIRECTORIES) {
            entries.append("D|").append(directory).append(System.lineSeparator());
        }
        for (String file : HELP_FILES) {
            entries.append("F|").append(file).append(System.lineSeparator());
        }
        entries.append(desktopFileSystem.explorerEntries());
        return entries.toString();
    }

    /** Returns the persistent computer-owned RobOS desktop filesystem. */
    public synchronized ComputerDesktopFileSystem getDesktopFileSystem() {
        return desktopFileSystem;
    }

    /** Returns robot files only for robots this viewer is allowed to access. */
    public synchronized String getExplorerEntries(ServerLevel level, UUID viewerId) {
        Vec3 center = Vec3.atCenterOf(worldPosition);
        List<RobotEntity> nearby = level.getEntitiesOfClass(
                        RobotEntity.class, new AABB(worldPosition).inflate(35.0D),
                        robot -> dev.silverwall.programmablerobot.interaction.RobotDiscoveryPolicy.isVisible(
                                robot.isAlive(), robot.canBeAccessedBy(viewerId),
                                robot.hasUpgrade(dev.silverwall.programmablerobot.upgrade.RobotUpgrade.ANTENNA),
                                robot.position().distanceToSqr(center)))
                .stream()
                .sorted(Comparator.comparing(RobotEntity::getRobotName, String.CASE_INSENSITIVE_ORDER))
                .limit(24)
                .toList();

        List<ComputerExplorerSnapshot.RobotEntry> snapshot = nearby.stream().map(robot -> {
            String root = "@" + robot.getUUID();
            int batteryPercent = Math.round(100.0F * robot.getBatteryLevel()
                    / Math.max(1, robot.getBatteryCapacity()));
            return new ComputerExplorerSnapshot.RobotEntry(
                    root, robot.getRobotName(), robot.getRobotColor(), robot.isRunning(),
                    batteryPercent, robot.isCharging(), robot.getAutomationLastEvent(),
                    robot.getAutomationLastOutcome(), robot.getProgramExplorerEntries(root));
        }).toList();
        return ComputerExplorerSnapshot.build(getExplorerEntries(), snapshot);
    }
    /** Returns the bounded saved fleet groups and roles for this computer. */
    public synchronized String getFleetProfileJson() {
        return fleetProfileJson;
    }

    /** Validates and persists a fleet profile without accepting arbitrary unbounded JSON. */
    public synchronized boolean setFleetProfileJson(String raw) {
        try {
            fleetProfileJson = RobotFleetProfile.serialize(RobotFleetProfile.parse(raw));
            setChanged();
            return true;
        } catch (RuntimeException exception) {
            return false;
        }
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
        output.putString("robot_fleet_profile", fleetProfileJson);
        output.putString("robos_desktop_files", GSON.toJson(desktopFileSystem.filesSnapshot()));
        output.putString("robos_desktop_directories", GSON.toJson(desktopFileSystem.directoriesSnapshot()));
        if (legacyMigrationPending) {
            output.putString("legacy_program_files", GSON.toJson(legacyProgramFiles));
            output.putString("legacy_program_directories", GSON.toJson(legacyProgramDirectories));
        }
    }

    @Override
    protected synchronized void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        String savedFleetProfile = input.getStringOr("robot_fleet_profile", RobotFleetProfile.EMPTY_JSON);
        try {
            fleetProfileJson = RobotFleetProfile.serialize(RobotFleetProfile.parse(savedFleetProfile));
        } catch (RuntimeException ignored) {
            fleetProfileJson = RobotFleetProfile.EMPTY_JSON;
        }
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

        Map<String, String> desktopFiles = Map.of();
        Set<String> desktopDirectories = Set.of();
        try {
            String savedFiles = input.getStringOr("robos_desktop_files", "");
            if (!savedFiles.isBlank()) {
                Map<String, String> loaded = GSON.fromJson(savedFiles, FILE_MAP_TYPE);
                if (loaded != null) desktopFiles = loaded;
            }
        } catch (RuntimeException ignored) { }
        try {
            String savedDirectories = input.getStringOr("robos_desktop_directories", "");
            if (!savedDirectories.isBlank()) {
                Set<String> loaded = GSON.fromJson(savedDirectories, DIR_SET_TYPE);
                if (loaded != null) desktopDirectories = loaded;
            }
        } catch (RuntimeException ignored) { }
        desktopFileSystem.restore(desktopFiles, desktopDirectories);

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
