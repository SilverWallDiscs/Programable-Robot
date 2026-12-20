package dev.silverwall.programmablerobot.mcp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Explicitly opt-in MCP bridge configuration. Credentials are stored as SHA-256 hashes only. */
public final class RobotMcpConfig {
    public static final String DIRECTORY = "programmable_robot/mcp";
    public static final String CONFIG_FILE = "mcp.json";
    public static final String SECRET_FILE = "bridge.secret";
    private static final int MAX_CONFIG_BYTES = 64 * 1024;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final SecureRandom RANDOM = new SecureRandom();

    private boolean enabled;
    private int bridgePort = 39_371;
    private int requestsPerMinute = 60;
    private boolean allowWorkflowRuns;
    private boolean allowWorkflowStops;
    private List<TokenEntry> tokens = new ArrayList<>();

    public static final class TokenEntry {
        private String id;
        private String tokenHash;
        private String minecraftPlayerUuid;
        private List<String> robots = new ArrayList<>();
        private List<String> scopes = new ArrayList<>();

        public TokenEntry() { }

        public String id() { return id; }
        public String tokenHash() { return tokenHash; }
        public String minecraftPlayerUuid() { return minecraftPlayerUuid; }
        public List<String> robots() { return robots == null ? List.of() : List.copyOf(robots); }
        public List<String> scopes() { return scopes == null ? List.of() : List.copyOf(scopes); }
    }

    public static RobotMcpConfig load(Path configDirectory) throws IOException {
        Path directory = configDirectory.resolve(DIRECTORY);
        Files.createDirectories(directory);
        Path configPath = directory.resolve(CONFIG_FILE);
        RobotMcpConfig config;
        if (!Files.exists(configPath)) {
            config = new RobotMcpConfig();
            Files.writeString(configPath, GSON.toJson(config) + System.lineSeparator(), StandardCharsets.UTF_8);
        } else {
            long size = Files.size(configPath);
            if (size > MAX_CONFIG_BYTES) throw new IOException("RobOS MCP config exceeds 64 KiB.");
            try {
                config = GSON.fromJson(Files.readString(configPath, StandardCharsets.UTF_8), RobotMcpConfig.class);
            } catch (RuntimeException exception) {
                throw new IOException("RobOS MCP config is invalid JSON.", exception);
            }
            if (config == null) config = new RobotMcpConfig();
        }
        config.sanitize();
        ensureBridgeSecret(directory.resolve(SECRET_FILE));
        return config;
    }

    public List<RobotMcpPrincipal> principals() {
        List<RobotMcpPrincipal> result = new ArrayList<>();
        if (tokens == null) return List.of();
        for (TokenEntry token : tokens) {
            if (token == null || token.id == null || !token.id.matches("[A-Za-z0-9_-]{1,32}")
                    || !isSha256(token.tokenHash) || token.robots == null || token.robots.isEmpty()
                    || token.scopes == null || token.scopes.isEmpty()) continue;
            UUID playerId;
            try {
                playerId = UUID.fromString(token.minecraftPlayerUuid);
            } catch (RuntimeException exception) {
                continue;
            }
            Set<String> robots = new LinkedHashSet<>();
            for (String raw : token.robots) {
                try {
                    robots.add(UUID.fromString(raw).toString());
                } catch (RuntimeException ignored) {
                    // Invalid allowlist entries are ignored, never widened.
                }
            }
            Set<String> scopes = new LinkedHashSet<>();
            for (String scope : token.scopes) {
                if (isKnownScope(scope)) scopes.add(scope);
            }
            if (!robots.isEmpty() && !scopes.isEmpty()) {
                result.add(new RobotMcpPrincipal(token.id, token.tokenHash.toLowerCase(), playerId, robots, scopes));
            }
        }
        return List.copyOf(result);
    }

    public RobotMcpPrincipal authenticate(String bearerToken) {
        if (!enabled || bearerToken == null || bearerToken.length() < 32 || bearerToken.length() > 256) return null;
        String candidate = sha256(bearerToken);
        byte[] candidateBytes = candidate.getBytes(StandardCharsets.US_ASCII);
        for (RobotMcpPrincipal principal : principals()) {
            byte[] expected = principal.tokenHash().getBytes(StandardCharsets.US_ASCII);
            if (MessageDigest.isEqual(expected, candidateBytes)) return principal;
        }
        return null;
    }

    public boolean enabled() { return enabled; }
    public int bridgePort() { return bridgePort; }
    public int requestsPerMinute() { return requestsPerMinute; }
    public boolean allowWorkflowRuns() { return allowWorkflowRuns; }
    public boolean allowWorkflowStops() { return allowWorkflowStops; }

    public static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    public static boolean isSha256(String value) {
        return value != null && value.matches("(?i)[a-f0-9]{64}");
    }

    public static boolean isKnownScope(String scope) {
        return scope != null && Set.of(
                "robots.list", "robots.status", "robot.inventory", "robot.logs",
                "program.list", "program.read", "flow.validate",
                "workflow.run", "workflow.status", "workflow.stop"
        ).contains(scope);
    }

    private void sanitize() {
        bridgePort = Math.max(1024, Math.min(65535, bridgePort));
        requestsPerMinute = Math.max(1, Math.min(600, requestsPerMinute));
        if (tokens == null) tokens = new ArrayList<>();
        if (tokens.size() > 64) tokens = new ArrayList<>(tokens.subList(0, 64));
    }

    private static void ensureBridgeSecret(Path secretPath) throws IOException {
        if (!Files.exists(secretPath)) {
            byte[] secret = new byte[32];
            RANDOM.nextBytes(secret);
            Files.writeString(secretPath, java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(secret)
                    + System.lineSeparator(), StandardCharsets.US_ASCII);
            try {
                Files.setPosixFilePermissions(secretPath, Set.of(
                        PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
            } catch (UnsupportedOperationException ignored) {
                // Windows ACLs are inherited from the config directory.
            }
        }
    }
}
