package dev.silverwall.programmablerobot.mcp;

import java.util.Set;
import java.util.UUID;
import java.nio.charset.StandardCharsets;

/** A named MCP credential with an explicit Minecraft identity, robot allowlist and scopes. */
public record RobotMcpPrincipal(
        String id,
        String tokenHash,
        UUID minecraftPlayerUuid,
        Set<String> robotUuids,
        Set<String> scopes
) {
    public RobotMcpPrincipal {
        id = id == null ? "" : id;
        tokenHash = tokenHash == null ? "" : tokenHash;
        robotUuids = robotUuids == null ? Set.of() : Set.copyOf(robotUuids);
        scopes = scopes == null ? Set.of() : Set.copyOf(scopes);
    }

    public boolean allowsRobot(UUID robotId) {
        return robotId != null && robotUuids.contains(robotId.toString());
    }

    public boolean hasScope(String scope) {
        return scope != null && scopes.contains(scope);
    }

    public boolean mayReadRobots() {
        return hasScope("robots.list");
    }

    public boolean mayRunFlows() {
        return hasScope("workflow.run");
    }

    public boolean mayStopFlows() {
        return hasScope("workflow.stop");
    }

    /** Stable per-credential owner ID, separate from the Minecraft UUID used for Security Lock checks. */
    public UUID runOwnerId() {
        return UUID.nameUUIDFromBytes(("robos-mcp:" + id + ":" + tokenHash).getBytes(StandardCharsets.UTF_8));
    }
}
