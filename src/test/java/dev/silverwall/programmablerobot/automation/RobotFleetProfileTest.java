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
    void rejectsOversizedAndUnsafeNames() {
        assertThrows(IllegalArgumentException.class, () -> RobotFleetProfile.saveGroup(
                RobotFleetProfile.EMPTY_JSON, "../fleet", List.of()));
        assertThrows(IllegalArgumentException.class, () -> RobotFleetProfile.parse("x".repeat(20_000)));
    }
}
