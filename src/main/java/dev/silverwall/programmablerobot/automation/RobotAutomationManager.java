package dev.silverwall.programmablerobot.automation;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** Evaluates per-robot events on the authoritative server tick. */
public final class RobotAutomationManager {
    private static final long TICKS_PER_SECOND = 20L;
    private static final long TICKS_PER_HOUR = 72_000L;

    private static final Map<MinecraftServer, Set<UUID>> STARTUP_SEEN =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<RobotEntity, ConfigCache> CONFIG_CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());

    private record ConfigCache(String source, RobotAutomationConfig config) {}

    private RobotAutomationManager() {}

    public static void tick(RobotEntity robot) {
        if (robot == null || !(robot.level() instanceof ServerLevel level) || !robot.isAlive()) return;

        RobotFleetCoordinator.tick(robot);
        RobotAutomationState state = robot.getAutomationState();
        long now = level.getGameTime();
        observePreviousRun(robot, state);

        RobotAutomationConfig config = configFor(robot).config();
        if (markStartupSeen(level.getServer(), robot.getUUID()) && config.enabled() && config.onStartup()) {
            enqueue(robot, state, "startup");
        }

        boolean charging = robot.isCharging();
        boolean redstone = readRedstone(level, robot);
        int batteryPercent = Math.round(100.0F * robot.getBatteryLevel()
                / Math.max(1, robot.getBatteryCapacity()));
        boolean batteryLow = config.lowBatteryPercent() > 0
                && batteryPercent <= config.lowBatteryPercent();

        if (!state.initialized) {
            state.lastCharging = charging;
            state.lastRedstonePowered = redstone;
            state.lastBatteryLow = batteryLow;
            state.lastLowBatteryThreshold = config.lowBatteryPercent();
            state.initialized = true;
        } else {
            if (state.lastLowBatteryThreshold != config.lowBatteryPercent()) {
                // Editing the threshold establishes a fresh baseline instead of a false edge.
                state.lastBatteryLow = batteryLow;
                state.lastLowBatteryThreshold = config.lowBatteryPercent();
            } else if (config.enabled() && config.lowBatteryPercent() > 0
                    && !state.lastBatteryLow && batteryLow) {
                enqueue(robot, state, "battery_low");
            }

            if (config.enabled() && config.onChargingStart() && !state.lastCharging && charging) {
                enqueue(robot, state, "charging_start");
            }
            if (config.enabled() && config.onChargingStop() && state.lastCharging && !charging) {
                enqueue(robot, state, "charging_stop");
            }
            if (config.enabled() && RobotAutomationConfig.shouldFireRedstone(
                    config.redstoneMode(), state.lastRedstonePowered, redstone)) {
                enqueue(robot, state, config.redstoneMode() == RobotAutomationConfig.RedstoneMode.RISING
                        ? "redstone_rising" : "redstone_falling");
            }

            state.lastCharging = charging;
            state.lastRedstonePowered = redstone;
            state.lastBatteryLow = batteryLow;
        }

        if (!config.enabled()) {
            state.clearPendingEvents();
            state.scheduledIntervalSeconds = config.intervalSeconds();
            state.nextIntervalGameTime = -1L;
            state.sensorConfiguration = "";
            state.scheduledSensorIntervalSeconds = -1;
            state.nextSensorGameTime = -1L;
            state.sensorInitialized = false;
            return;
        }

        tickInterval(robot, state, config, now);
        tickSensor(level, robot, state, config, now);
        processPending(robot, state, config, now);
    }

    private static ConfigCache configFor(RobotEntity robot) {
        String source = robot.getProgramFile(RobotAutomationConfig.FILE_PATH);
        if (source == null) source = RobotAutomationConfig.DEFAULT_JSON;

        synchronized (CONFIG_CACHE) {
            ConfigCache cached = CONFIG_CACHE.get(robot);
            if (cached != null && cached.source().equals(source)) return cached;

            RobotAutomationConfig parsed;
            try {
                parsed = RobotAutomationConfig.parse(source);
            } catch (IllegalArgumentException exception) {
                parsed = RobotAutomationConfig.defaults();
                String message = exception.getMessage() == null ? "invalid JSON" : exception.getMessage();
                robot.appendLog("[AUTOMATION] " + message
                        + " Events are disabled until config/automation.json is fixed.");
                ProgrammableRobot.LOGGER.warn("Invalid automation settings for robot {}: {}",
                        robot.getUUID(), message);
            }
            ConfigCache next = new ConfigCache(source, parsed);
            CONFIG_CACHE.put(robot, next);
            return next;
        }
    }

    private static boolean markStartupSeen(MinecraftServer server, UUID robotId) {
        synchronized (STARTUP_SEEN) {
            return STARTUP_SEEN.computeIfAbsent(server, ignored -> new HashSet<>()).add(robotId);
        }
    }

    private static void tickInterval(RobotEntity robot, RobotAutomationState state,
                                     RobotAutomationConfig config, long now) {
        int interval = config.intervalSeconds();
        if (interval <= 0) {
            state.scheduledIntervalSeconds = interval;
            state.nextIntervalGameTime = -1L;
            return;
        }
        if (state.scheduledIntervalSeconds != interval || state.nextIntervalGameTime < 0L) {
            state.scheduledIntervalSeconds = interval;
            state.nextIntervalGameTime = now + interval * TICKS_PER_SECOND;
            return;
        }
        if (now >= state.nextIntervalGameTime) {
            enqueue(robot, state, "interval");
            // Never replay a backlog after an unload or restart.
            state.nextIntervalGameTime = now + interval * TICKS_PER_SECOND;
        }
    }

    private static void tickSensor(ServerLevel level, RobotEntity robot, RobotAutomationState state,
                                   RobotAutomationConfig config, long now) {
        if (!config.hasSensorCondition()) {
            state.sensorConfiguration = "";
            state.scheduledSensorIntervalSeconds = -1;
            state.nextSensorGameTime = -1L;
            state.sensorInitialized = false;
            return;
        }

        String key = config.sensorConfigurationKey();
        if (!key.equals(state.sensorConfiguration)
                || state.scheduledSensorIntervalSeconds != config.sensorIntervalSeconds()
                || state.nextSensorGameTime < 0L) {
            state.sensorConfiguration = key;
            state.scheduledSensorIntervalSeconds = config.sensorIntervalSeconds();
            state.nextSensorGameTime = now + config.sensorIntervalSeconds() * TICKS_PER_SECOND;
            state.sensorInitialized = false;
            return;
        }
        if (now < state.nextSensorGameTime) return;

        boolean detected = sensorDetected(level, robot, config);
        if (state.sensorInitialized && RobotAutomationConfig.shouldFireSensor(
                config.sensorMode(), state.lastSensorDetected, detected)) {
            enqueue(robot, state, config.sensorMode() == RobotAutomationConfig.SensorMode.ENTER
                    ? "sensor_enter" : "sensor_exit");
        }
        state.lastSensorDetected = detected;
        state.sensorInitialized = true;
        // A lag spike causes one bounded scan, never a burst of missed scans.
        state.nextSensorGameTime = now + config.sensorIntervalSeconds() * TICKS_PER_SECOND;
    }

    private static boolean sensorDetected(ServerLevel level, RobotEntity robot,
                                           RobotAutomationConfig config) {
        int radius = config.sensorRadius();
        if (!config.sensorEntityId().isEmpty()) {
            AABB area = new AABB(robot.blockPosition()).inflate(radius);
            boolean entityFound = !level.getEntitiesOfClass(Entity.class, area,
                    entity -> entity != robot && BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType())
                            .toString().equals(config.sensorEntityId())).isEmpty();
            if (entityFound) return true;
        }

        if (!config.sensorBlockId().isEmpty()) {
            BlockPos center = robot.blockPosition();
            for (int x = -radius; x <= radius; x++) {
                for (int y = -radius; y <= radius; y++) {
                    for (int z = -radius; z <= radius; z++) {
                        BlockPos pos = center.offset(x, y, z);
                        if (!level.hasChunkAt(pos)) continue;
                        String id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
                        if (id.equals(config.sensorBlockId())) return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean readRedstone(ServerLevel level, RobotEntity robot) {
        BlockPos feet = robot.blockPosition();
        return level.hasNeighborSignal(feet) || level.hasNeighborSignal(feet.below());
    }

    private static void enqueue(RobotEntity robot, RobotAutomationState state, String event) {
        if (state.enqueue(event)) {
            robot.appendLog("[AUTOMATION] Event queued: " + event + ".");
        } else if (state.isQueueFull() && !state.queueOverflowLogged) {
            state.queueOverflowLogged = true;
            robot.appendLog("[AUTOMATION] Event queue full; additional triggers are being dropped.");
        }
    }

    private static void processPending(RobotEntity robot, RobotAutomationState state,
                                       RobotAutomationConfig config, long now) {
        if (!state.hasPendingEvents() || robot.isRunning() || robot.isRemoteControlled()) return;
        if (now < state.nextAllowedRunGameTime) return;

        if (state.quotaWindowStartGameTime < 0L || now < state.quotaWindowStartGameTime
                || now - state.quotaWindowStartGameTime >= TICKS_PER_HOUR) {
            state.quotaWindowStartGameTime = now;
            state.runsInQuotaWindow = 0;
            state.quotaNoticeLogged = false;
        }
        if (state.runsInQuotaWindow >= config.maxRunsPerHour()) {
            if (state.pendingEvents != null && !state.pendingEvents.isEmpty()) {
                state.lastEvent = state.pendingEvents.get(0);
            }
            state.lastOutcome = "QUOTA LIMIT";
            if (!state.quotaNoticeLogged) {
                state.quotaNoticeLogged = true;
                robot.appendLog("[AUTOMATION] Hourly run quota reached (" + config.maxRunsPerHour()
                        + "). Pending events will wait for the next quota window.");
            }
            return;
        }

        String event = state.pollEvent();
        if (event == null) return;
        state.queueOverflowLogged = false;
        state.lastEvent = event;
        state.lastRunGameTime = now;
        // Failed validation/admission attempts are throttled too, avoiding repeated work on a bad main file.
        state.nextAllowedRunGameTime = now + config.cooldownSeconds() * TICKS_PER_SECOND;
        if (RobotProgramLauncher.launchMain(robot, event)) {
            state.runsInQuotaWindow++;
            state.lastOutcome = "RUNNING";
            state.observedRunning = true;
        } else {
            state.lastOutcome = "REJECTED";
        }
    }

    private static void observePreviousRun(RobotEntity robot, RobotAutomationState state) {
        if (!state.observedRunning || robot.isRunning()) return;
        String outcome = robot.getRuntimeMessage();
        if (outcome == null || outcome.isBlank() || outcome.equals("IDLE") || outcome.equals("RUNNING")) {
            outcome = "INTERRUPTED";
        }
        String safe = outcome.replace('|', '/').replace('\n', ' ').replace('\r', ' ');
        state.lastOutcome = safe.substring(0, Math.min(120, safe.length()));
        state.observedRunning = false;
        robot.appendLog("[AUTOMATION] Event '" + state.lastEvent + "' finished: " + state.lastOutcome + ".");
    }
}
