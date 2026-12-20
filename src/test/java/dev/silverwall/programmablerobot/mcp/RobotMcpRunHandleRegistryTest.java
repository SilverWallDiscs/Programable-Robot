package dev.silverwall.programmablerobot.mcp;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RobotMcpRunHandleRegistryTest {
    @Test
    void handlesAreVisibleOnlyToThePrincipalThatCreatedThem() {
        RobotMcpRunHandleRegistry registry = new RobotMcpRunHandleRegistry();
        UUID robot = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        var handle = registry.register(robot, owner, "main.rflow", 10_000);

        assertEquals(handle, registry.find(handle.id(), owner, 10_001));
        assertNull(registry.find(handle.id(), other, 10_001));
        assertNull(registry.find(UUID.randomUUID(), owner, 10_001));
    }

    @Test
    void handlesExpireAfterSixHoursAndArePruned() {
        RobotMcpRunHandleRegistry registry = new RobotMcpRunHandleRegistry();
        UUID owner = UUID.randomUUID();
        var handle = registry.register(UUID.randomUUID(), owner, "main.rflow", 1_000);

        assertNotNull(registry.find(handle.id(), owner,
                1_000 + RobotMcpRunHandleRegistry.RETENTION_MILLIS - 1));
        assertNull(registry.find(handle.id(), owner,
                1_000 + RobotMcpRunHandleRegistry.RETENTION_MILLIS));
        assertEquals(0, registry.size(1_000 + RobotMcpRunHandleRegistry.RETENTION_MILLIS));
    }

    @Test
    void registryEvictsOldestEntryAtItsCapacity() {
        RobotMcpRunHandleRegistry registry = new RobotMcpRunHandleRegistry();
        UUID owner = UUID.randomUUID();
        var first = registry.register(UUID.randomUUID(), owner, "one.rflow", 1_000);
        for (int i = 1; i < RobotMcpRunHandleRegistry.MAX_HANDLES + 1; i++) {
            registry.register(UUID.randomUUID(), owner, "flow-" + i + ".rflow", 1_000 + i);
        }
        assertEquals(RobotMcpRunHandleRegistry.MAX_HANDLES, registry.size(2_000));
        assertNull(registry.find(first.id(), owner, 2_000));
    }
}
