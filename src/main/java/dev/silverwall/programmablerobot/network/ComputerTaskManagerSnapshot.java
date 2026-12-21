package dev.silverwall.programmablerobot.network;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.silverwall.programmablerobot.automation.RobotFleetProfile;
import dev.silverwall.programmablerobot.block.ComputerBlockEntity;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.interaction.RobotDiscoveryPolicy;
import dev.silverwall.programmablerobot.python.RobotMainProgramPolicy;
import dev.silverwall.programmablerobot.python.RobotPythonRuntime;
import dev.silverwall.programmablerobot.upgrade.RobotUpgrade;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Builds the bounded, permission-filtered Task Manager/Fleet snapshot.
 *
 * The networking layer sends and caches this exact document; Fabric GameTests
 * can call the same builder against a live level without needing a fake packet player.
 */
public final class ComputerTaskManagerSnapshot {
    private static final Gson GSON = new Gson();
    private static final int MAX_ROBOTS = 24;

    private ComputerTaskManagerSnapshot() {}

    /**
     * @return the encoded snapshot, or {@code null} when even the reduced payload
     *         cannot fit the custom-payload budget.
     */
    public static String build(UUID viewerId, ServerLevel level, ComputerBlockEntity computer) {
        if (viewerId == null || level == null || computer == null) {
            throw new IllegalArgumentException("Task Manager snapshot requires a viewer, server level and computer.");
        }

        RobotPythonRuntime.SchedulerSnapshot scheduler = RobotPythonRuntime.schedulerSnapshot();
        JsonObject snapshot = new JsonObject();
        snapshot.addProperty("activeWorkers", scheduler.activeWorkers());
        snapshot.addProperty("workerCapacity", scheduler.workerCapacity());
        snapshot.addProperty("queuedRuns", scheduler.queuedRuns());
        snapshot.addProperty("queueCapacity", scheduler.queueCapacity());

        RobotFleetProfile.Profile fleet = RobotFleetProfile.parse(computer.getFleetProfileJson());
        JsonArray groups = new JsonArray();
        for (RobotFleetProfile.Group group : fleet.groups()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("name", group.name());
            JsonArray members = new JsonArray();
            group.robotIds().forEach(members::add);
            entry.add("robots", members);
            groups.add(entry);
        }
        snapshot.add("groups", groups);

        JsonArray roles = new JsonArray();
        for (RobotFleetProfile.Role role : fleet.roles()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("name", role.name());
            entry.addProperty("minimumBattery", role.minimumBatteryPercent());
            entry.addProperty("requireIdle", role.requireIdle());
            JsonArray required = new JsonArray();
            role.requiredUpgrades().forEach(required::add);
            entry.add("requiredUpgrades", required);
            roles.add(entry);
        }
        snapshot.add("roles", roles);

        Vec3 center = Vec3.atCenterOf(computer.getBlockPos());
        List<RobotEntity> nearby = level.getEntitiesOfClass(
                        RobotEntity.class, new AABB(computer.getBlockPos()).inflate(35.0D),
                        robot -> RobotDiscoveryPolicy.isVisible(
                                robot.isAlive(), robot.canBeAccessedBy(viewerId),
                                robot.hasUpgrade(RobotUpgrade.ANTENNA),
                                robot.position().distanceToSqr(center)))
                .stream()
                .sorted(Comparator.comparing(
                        RobotEntity::getRobotName, String.CASE_INSENSITIVE_ORDER))
                .limit(MAX_ROBOTS)
                .toList();

        JsonArray entries = new JsonArray();
        for (RobotEntity robot : nearby) {
            RobotPythonRuntime.ProcessSnapshot process = RobotPythonRuntime.processSnapshot(robot);
            String defaultEntry = RobotMainProgramPolicy.select(robot.getProgramFiles()) ==
                    RobotMainProgramPolicy.EntryPoint.FLOW
                    ? RobotMainProgramPolicy.MAIN_FLOW : RobotMainProgramPolicy.MAIN_PYTHON;
            String programFile = process.programFile() == null || process.programFile().isBlank()
                    ? defaultEntry : process.programFile();
            String runtimeMessage = safeText(robot.getRuntimeMessage(), 180);
            String processState = process.state() == null || process.state().isBlank()
                    ? (robot.isRemoteControlled() ? "MANUAL" : runtimeMessage)
                    : process.state();
            if (processState.isBlank()) processState = "IDLE";

            String logs = robot.getLogs();
            String recentLog = lastLogLine(logs, false);
            String lastError = lastLogLine(logs, true);
            if (lastError.isBlank() &&
                    (runtimeMessage.startsWith("ERROR") || runtimeMessage.startsWith("FLOW REJECTED") ||
                            runtimeMessage.contains("QUEUE FULL"))) {
                lastError = runtimeMessage;
            }

            int battery = Math.round(100.0F * robot.getBatteryLevel() /
                    Math.max(1, robot.getBatteryCapacity()));
            JsonObject entry = new JsonObject();
            entry.addProperty("root", "@" + robot.getUUID());
            entry.addProperty("name", safeText(robot.getRobotName(), 48));
            entry.addProperty("color", safeText(robot.getRobotColor(), 24));
            entry.addProperty("battery", Math.max(0, Math.min(100, battery)));
            entry.addProperty("charging", robot.isCharging());
            entry.addProperty("remote", robot.isRemoteControlled());
            entry.addProperty("state", safeText(processState, 32));
            entry.addProperty("programFile", safeText(programFile, 128));
            entry.addProperty("defaultEntry", defaultEntry);
            entry.addProperty("runtimeMillis", Math.max(0L, process.elapsedMillis()));
            entry.addProperty("queuePosition", Math.max(0, process.queuePosition()));
            entry.addProperty("activeNode", safeText(process.activeNodeId(), 80));
            entry.addProperty("recentLog", recentLog);
            entry.addProperty("lastError", lastError);
            entry.addProperty("lastEvent", safeText(robot.getAutomationLastEvent(), 80));
            entry.addProperty("lastOutcome", safeText(robot.getAutomationLastOutcome(), 120));

            List<String> upgrades = new ArrayList<>();
            for (RobotUpgrade upgrade : RobotUpgrade.values()) {
                if (robot.hasUpgrade(upgrade)) upgrades.add(upgrade.id());
            }
            entry.addProperty("upgrades", String.join(",", upgrades));
            entries.add(entry);
        }
        snapshot.add("robots", entries);

        String encoded = GSON.toJson(snapshot);
        if (encoded.length() > ComputerTaskManagerPayload.MAX_SNAPSHOT_CHARS) {
            // Keep the most useful recent entries rather than risk an oversized custom payload.
            while (entries.size() > 8 && encoded.length() > ComputerTaskManagerPayload.MAX_SNAPSHOT_CHARS) {
                entries.remove(entries.size() - 1);
                encoded = GSON.toJson(snapshot);
            }
        }
        return encoded.length() <= ComputerTaskManagerPayload.MAX_SNAPSHOT_CHARS ? encoded : null;
    }

    private static String lastLogLine(String logs, boolean errorOnly) {
        if (logs == null || logs.isBlank()) return "";
        String[] lines = logs.split("\\R");
        for (int i = lines.length - 1; i >= 0; i--) {
            String line = lines[i].strip();
            if (line.isBlank()) continue;
            if (errorOnly && !line.contains("[ERROR]")) continue;
            return safeText(line, errorOnly ? 180 : 140);
        }
        return "";
    }

    private static String safeText(String value, int maximum) {
        if (value == null) return "";
        String safe = value.replace('|', '/').replace('\r', ' ').replace('\n', ' ').strip();
        return safe.substring(0, Math.min(maximum, safe.length()));
    }
}
