package dev.silverwall.programmablerobot.mcp;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RobotMcpConfigTest {
    @TempDir
    Path configDirectory;

    @Test
    void mcpIsDisabledByDefaultAndDoesNotCreateAnExternalBridgeSecret() throws Exception {
        RobotMcpConfig config = RobotMcpConfig.load(configDirectory);
        Path directory = configDirectory.resolve(RobotMcpConfig.DIRECTORY);

        assertFalse(config.enabled());
        assertFalse(Files.exists(directory.resolve("does-not-exist")));
        assertFalse(Files.exists(directory.resolve("bridge.secret")),
                "The in-process MCP server must not create a companion bridge secret.");
        assertEquals(39_371, config.httpPort());
        assertNull(config.authenticate("a".repeat(48)));
    }

    @Test
    void authenticationRequiresEnabledBridgeHashedTokenAndExplicitRobotUuidAllowlist() throws Exception {
        String token = "robos-test-access-token-that-is-long-enough";
        UUID player = UUID.randomUUID();
        UUID robot = UUID.randomUUID();
        String configJson = """
                {
                  "enabled": true,
                  "bridgePort": 39420,
                  "requestsPerMinute": 9999,
                  "allowWorkflowRuns": false,
                  "allowWorkflowStops": false,
                  "tokens": [{
                    "id": "operator-one",
                    "tokenHash": "%s",
                    "minecraftPlayerUuid": "%s",
                    "robots": ["%s"],
                    "scopes": ["robots.list", "robots.status", "program.read"]
                  }]
                }
                """.formatted(RobotMcpConfig.sha256(token), player, robot);

        writeConfig(configJson);
        RobotMcpConfig config = RobotMcpConfig.load(configDirectory);
        RobotMcpPrincipal principal = config.authenticate(token);

        assertNotNull(principal);
        assertEquals("operator-one", principal.id());
        assertEquals(player, principal.minecraftPlayerUuid());
        assertTrue(principal.allowsRobot(robot));
        assertFalse(principal.allowsRobot(UUID.randomUUID()));
        assertTrue(principal.hasScope("program.read"));
        assertFalse(principal.hasScope("workflow.run"));
        assertEquals(600, config.requestsPerMinute());
        assertEquals(39_420, config.httpPort());
        assertFalse(config.allowWorkflowRuns());
        assertFalse(config.allowWorkflowStops());
        assertNull(config.authenticate("different-token-that-is-long-enough"));
    }

    @Test
    void unknownScopesAndInvalidRobotIdentifiersDoNotWidenAccess() throws Exception {
        String token = "another-test-access-token-that-is-long-enough";
        String configJson = """
                {
                  "enabled": true,
                  "tokens": [{
                    "id": "read-only",
                    "tokenHash": "%s",
                    "minecraftPlayerUuid": "%s",
                    "robots": ["not-a-uuid", "*"],
                    "scopes": ["robots.list", "server.admin", "shell.execute"]
                  }]
                }
                """.formatted(RobotMcpConfig.sha256(token), UUID.randomUUID());

        writeConfig(configJson);
        RobotMcpConfig config = RobotMcpConfig.load(configDirectory);

        assertNull(config.authenticate(token),
                "A token whose robot allowlist contains no explicit UUID must never authenticate.");
    }

    @Test
    void principalsRequireAValidMinecraftIdentityAndKnownScope() throws Exception {
        String token = "scope-check-access-token-that-is-long-enough";
        String configJson = """
                {
                  "enabled": true,
                  "tokens": [{
                    "id": "invalid-identity",
                    "tokenHash": "%s",
                    "minecraftPlayerUuid": "invalid",
                    "robots": ["%s"],
                    "scopes": ["robots.list"]
                  }]
                }
                """.formatted(RobotMcpConfig.sha256(token), UUID.randomUUID());

        writeConfig(configJson);
        RobotMcpConfig config = RobotMcpConfig.load(configDirectory);
        assertNull(config.authenticate(token));
    }

    private void writeConfig(String json) throws Exception {
        Path directory = configDirectory.resolve(RobotMcpConfig.DIRECTORY);
        Files.createDirectories(directory);
        Files.writeString(directory.resolve(RobotMcpConfig.CONFIG_FILE), json);
    }
}
