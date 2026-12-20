package dev.silverwall.programmablerobot.automation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RobotAutomationConfigTest {
    @Test
    void defaultsAreSafeAndDisabled() {
        RobotAutomationConfig config = RobotAutomationConfig.defaults();
        assertFalse(config.enabled());
        assertFalse(config.onStartup());
        assertEquals(0, config.intervalSeconds());
        assertEquals(0, config.lowBatteryPercent());
        assertEquals(RobotAutomationConfig.RedstoneMode.OFF, config.redstoneMode());
        assertEquals(12, config.maxRunsPerHour());
        assertEquals(10, config.cooldownSeconds());
    }

    @Test
    void parsesSensorTargetsAndClampsUntrustedLimits() {
        RobotAutomationConfig config = RobotAutomationConfig.parse("""
                {
                  "enabled": true,
                  "interval_seconds": -20,
                  "low_battery_percent": 150,
                  "redstone": "rising",
                  "cooldown_seconds": 0,
                  "max_runs_per_hour": 999,
                  "sensor": {
                    "entity_id": "minecraft:zombie",
                    "block_id": "minecraft:diamond_ore",
                    "radius": 99,
                    "interval_seconds": 1,
                    "mode": "exit"
                  }
                }
                """);

        assertTrue(config.enabled());
        assertEquals(0, config.intervalSeconds());
        assertEquals(100, config.lowBatteryPercent());
        assertEquals(RobotAutomationConfig.RedstoneMode.RISING, config.redstoneMode());
        assertEquals(1, config.cooldownSeconds());
        assertEquals(60, config.maxRunsPerHour());
        assertEquals(8, config.sensorRadius());
        assertEquals(5, config.sensorIntervalSeconds());
        assertEquals("minecraft:zombie", config.sensorEntityId());
        assertEquals("minecraft:diamond_ore", config.sensorBlockId());
        assertEquals(RobotAutomationConfig.SensorMode.EXIT, config.sensorMode());
        assertTrue(config.hasSensorCondition());
    }

    @Test
    void invalidResourceIdsAndEnumsFallBackSafely() {
        RobotAutomationConfig config = RobotAutomationConfig.parse("""
                {
                  "redstone": "always",
                  "sensor": {
                    "entity_id": "../../zombie",
                    "block_id": "NOT A BLOCK",
                    "mode": "unknown"
                  }
                }
                """);

        assertEquals(RobotAutomationConfig.RedstoneMode.OFF, config.redstoneMode());
        assertEquals(RobotAutomationConfig.SensorMode.ENTER, config.sensorMode());
        assertEquals("", config.sensorEntityId());
        assertEquals("", config.sensorBlockId());
        assertFalse(config.hasSensorCondition());
    }

    @Test
    void malformedJsonIsRejectedInsteadOfSilentlyEnablingAutomation() {
        assertThrows(IllegalArgumentException.class,
                () -> RobotAutomationConfig.parse("{ enabled: true "));
        assertThrows(IllegalArgumentException.class,
                () -> RobotAutomationConfig.parse("[]"));
    }

    @Test
    void redstoneAndSensorTriggersOnlyFireOnConfiguredEdges() {
        assertTrue(RobotAutomationConfig.shouldFireRedstone(
                RobotAutomationConfig.RedstoneMode.RISING, false, true));
        assertFalse(RobotAutomationConfig.shouldFireRedstone(
                RobotAutomationConfig.RedstoneMode.RISING, true, true));
        assertTrue(RobotAutomationConfig.shouldFireRedstone(
                RobotAutomationConfig.RedstoneMode.FALLING, true, false));
        assertFalse(RobotAutomationConfig.shouldFireRedstone(
                RobotAutomationConfig.RedstoneMode.OFF, false, true));

        assertTrue(RobotAutomationConfig.shouldFireSensor(
                RobotAutomationConfig.SensorMode.ENTER, false, true));
        assertFalse(RobotAutomationConfig.shouldFireSensor(
                RobotAutomationConfig.SensorMode.ENTER, true, true));
        assertTrue(RobotAutomationConfig.shouldFireSensor(
                RobotAutomationConfig.SensorMode.EXIT, true, false));
    }
}
