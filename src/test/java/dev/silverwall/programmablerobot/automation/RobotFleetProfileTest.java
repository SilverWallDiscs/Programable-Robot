package dev.silverwall.programmablerobot.automation;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RobotFleetProfileTest {
    @Test
    void groupsRoundTripWithUniqueRobotIds() {
        UUID first = UUID.randomUUID();
        String saved = RobotFleetProfile.saveGroup(RobotFleetProfile.EMPTY_JSON, "Mining Team",
                List.of(first, first, UUID.randomUUID()));
        RobotFleetProfile.Profile parsed = RobotFleetProfile.parse(saved);

        assertEquals(1, parsed.groups().size());
        assertEquals(2, parsed.groups().getFirst().robotIds().size());
        assertEquals("Mining Team", parsed.groups().getFirst().name());
    }

    @Test
    void groupNamesAreCaseInsensitiveAndCanBeReplaced() {
        UUID id = UUID.randomUUID();
        String first = RobotFleetProfile.saveGroup(RobotFleetProfile.EMPTY_JSON, "Scouts", List.of(id));
        String second = RobotFleetProfile.saveGroup(first, "scouts", List.of());
        RobotFleetProfile.Profile parsed = RobotFleetProfile.parse(second);

        assertEquals(1, parsed.groups().size());
        assertTrue(parsed.groups().getFirst().robotIds().isEmpty());
    }

    @Test
    void roleRejectsUnknownUpgradeAndStoresBatteryPolicy() {
        assertThrows(IllegalArgumentException.class, () -> RobotFleetProfile.saveRole(
                RobotFleetProfile.EMPTY_JSON, "Miner", 30, List.of("not_real"), true));

        String saved = RobotFleetProfile.saveRole(RobotFleetProfile.EMPTY_JSON,
                "Miner", 45, List.of("scanner", "long_arm"), true);
        RobotFleetProfile.Role role = RobotFleetProfile.parse(saved).roles().getFirst();
        assertEquals(45, role.minimumBatteryPercent());
        assertEquals(List.of("scanner", "long_arm"), role.requiredUpgrades());
        assertTrue(role.requireIdle());
    }

    @Test
    void rolesCanRequireAllSixInstalledUpgradeSlots() {
        List<String> upgrades = List.of(
                "extended_battery", "network_module", "thermal_visor",
                "farming_module", "turbo_servos", "security_lock");
        String saved = RobotFleetProfile.saveRole(RobotFleetProfile.EMPTY_JSON,
                "Long Fleet Role Name For Testing", 75, upgrades, true);

        RobotFleetProfile.Role role = RobotFleetProfile.parse(saved).roles().getFirst();
        assertEquals(6, role.requiredUpgrades().size());
        assertEquals(upgrades, role.requiredUpgrades());
        assertThrows(IllegalArgumentException.class, () -> RobotFleetProfile.saveRole(
                RobotFleetProfile.EMPTY_JSON, "Too Many", 0,
                List.of("extended_battery", "network_module", "thermal_visor",
                        "farming_module", "turbo_servos", "security_lock", "scanner"), true));
    }

    @Test
    void taskDeliveryIsPersistedAndRemainsIdempotentAcrossProfileEdits() {
        UUID request = UUID.randomUUID();
        UUID robot = UUID.randomUUID();
        String grouped = RobotFleetProfile.saveGroup(RobotFleetProfile.EMPTY_JSON, "Scouts", List.of(robot));
        String delivered = RobotFleetProfile.recordTaskDelivery(grouped, request, robot);

        assertTrue(RobotFleetProfile.wasTaskDelivered(delivered, request, robot));
        assertEquals(delivered, RobotFleetProfile.recordTaskDelivery(delivered, request, robot));

        String withRole = RobotFleetProfile.saveRole(delivered, "Scout", 25,
                List.of("scanner"), true);
        assertTrue(RobotFleetProfile.wasTaskDelivered(withRole, request, robot));
        assertEquals(1, RobotFleetProfile.parse(withRole).groups().size());
        assertEquals(1, RobotFleetProfile.parse(withRole).roles().size());

        // The computer block entity stores this profile as a string in NBT.
        // Parsing and serializing it simulates the persisted value after a restart.
        String restoredProfile = RobotFleetProfile.serialize(RobotFleetProfile.parse(withRole));
        assertTrue(RobotFleetProfile.wasTaskDelivered(restoredProfile, request, robot));
        assertEquals(restoredProfile,
                RobotFleetProfile.recordTaskDelivery(restoredProfile, request, robot));
    }

    @Test
    void deliveryHistoryIsBoundedToTheMostRecentRequests() {
        UUID robot = UUID.randomUUID();
        String profile = RobotFleetProfile.EMPTY_JSON;
        UUID first = null;
        UUID last = null;
        for (int i = 0; i < RobotFleetProfile.MAX_DELIVERED_TASKS + 1; i++) {
            UUID request = UUID.randomUUID();
            if (i == 0) first = request;
            last = request;
            profile = RobotFleetProfile.recordTaskDelivery(profile, request, robot);
        }

        assertFalse(RobotFleetProfile.wasTaskDelivered(profile, first, robot));
        assertTrue(RobotFleetProfile.wasTaskDelivered(profile, last, robot));
        assertEquals(RobotFleetProfile.MAX_DELIVERED_TASKS,
                RobotFleetProfile.parse(profile).deliveredTasks().size());
    }

    @Test
    void runtimeAdmissionRollbackRestoresDeliveryHistoryAndAllowsSameRequestRetry() {
        UUID robot = UUID.randomUUID();
        String previousProfile = RobotFleetProfile.EMPTY_JSON;
        UUID oldestRequest = null;
        for (int i = 0; i < RobotFleetProfile.MAX_DELIVERED_TASKS; i++) {
            UUID request = UUID.randomUUID();
            if (i == 0) oldestRequest = request;
            previousProfile = RobotFleetProfile.recordTaskDelivery(previousProfile, request, robot);
        }

        UUID failedRequest = UUID.randomUUID();
        String committedProfile = RobotFleetProfile.recordTaskDelivery(
                previousProfile, failedRequest, robot);
        assertFalse(RobotFleetProfile.wasTaskDelivered(committedProfile, oldestRequest, robot));

        String rolledBackProfile = RobotFleetProfile.rollbackTaskDelivery(
                committedProfile, previousProfile, failedRequest, robot);
        assertEquals(RobotFleetProfile.serialize(RobotFleetProfile.parse(previousProfile)),
                rolledBackProfile);
        assertTrue(RobotFleetProfile.wasTaskDelivered(rolledBackProfile, oldestRequest, robot));
        assertFalse(RobotFleetProfile.wasTaskDelivered(rolledBackProfile, failedRequest, robot));

        String retriedProfile = RobotFleetProfile.recordTaskDelivery(
                rolledBackProfile, failedRequest, robot);
        assertTrue(RobotFleetProfile.wasTaskDelivered(retriedProfile, failedRequest, robot));
    }

    @Test
    void rejectsOversizedAndUnsafeNames() {
        assertThrows(IllegalArgumentException.class, () -> RobotFleetProfile.saveGroup(
                RobotFleetProfile.EMPTY_JSON, "../fleet", List.of()));
        assertThrows(IllegalArgumentException.class, () -> RobotFleetProfile.parse("x".repeat(30_000)));
    }
}
