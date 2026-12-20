package dev.silverwall.programmablerobot.mcp;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

/**
 * Persistent, server-local RobOS MCP settings.
 *
 * The bearer token is kept in a separate owner-only file; only its SHA-256 digest is
 * retained in memory. The HTTP listener is deliberately fixed to 127.0.0.1.
 */
public final class RobosMcpConfig {
    private static final String CONFIG_FILE = "programmable_robot_mcp.properties";
    private static final String TOKEN_FILE = "programmable_robot_mcp.token";
    private static final int DEFAULT_PORT = 8765;
    private static final int MAX_ALLOWED_ROBOTS = 128;

    private final boolean enabled;
    private final int port;
    private final boolean readEnabled;
    private final boolean executionEnabled;
    private final UUID principalUuid;
    private final Set<UUID> allowedRobotUuids;
    private final int maxRequestsPerMinute;
    private final int maxInFlight;
    private final int maxRequestBytes;
    private final int requestTimeoutMillis;
    private final byte[] tokenDigest;

    private RobosMcpConfig(boolean enabled, int port, boolean readEnabled, boolean executionEnabled,
                           UUID principalUuid, Set<UUID> allowedRobotUuids,
                           int maxRequestsPerMinute, int maxInFlight, int maxRequestBytes,
                           int requestTimeoutMillis, byte[] tokenDigest) {
        this.enabled = enabled;
        this.port = port;
        this.readEnabled = readEnabled;
        this.executionEnabled = executionEnabled;
        this.principalUuid = principalUuid;
        this.allowedRobotUuids = Set.copyOf(allowedRobotUuids);
        this.maxRequestsPerMinute = maxRequestsPerMinute;
        this.maxInFlight = maxInFlight;
        this.maxRequestBytes = maxRequestBytes;
        this.requestTimeoutMillis = requestTimeoutMillis;
        this.tokenDigest = tokenDigest.clone();
    }

    public static RobosMcpConfig load() throws IOException {
        Path configDirectory = FabricLoader.getInstance().getConfigDir();
        Files.createDirectories(configDirectory);
        Path configPath = configDirectory.resolve(CONFIG_FILE);
        Path tokenPath = configDirectory.resolve(TOKEN_FILE);

        Properties properties = new Properties();
        if (Files.notExists(configPath)) {
            properties.setProperty("enabled", "false");
            properties.setProperty("port", Integer.toString(DEFAULT_PORT));
            properties.setProperty("read_enabled", "true");
            properties.setProperty("execute_enabled", "false");
            properties.setProperty("principal_uuid", UUID.randomUUID().toString());
            properties.setProperty("allowed_robot_uuids", "");
            properties.setProperty("max_requests_per_minute", "120");
            properties.setProperty("max_in_flight", "8");
            properties.setProperty("max_request_bytes", "65536");
            properties.setProperty("request_timeout_ms", "5000");
            store(properties, configPath);
        }

        try (Reader reader = Files.newBufferedReader(configPath, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }

        boolean changed = false;
        UUID principal = parseUuid(properties.getProperty("principal_uuid"));
        if (principal == null) {
            principal = UUID.randomUUID();
            properties.setProperty("principal_uuid", principal.toString());
            changed = true;
        }

        changed |= ensure(properties, "enabled", "false");
        changed |= ensure(properties, "port", Integer.toString(DEFAULT_PORT));
        changed |= ensure(properties, "read_enabled", "true");
        changed |= ensure(properties, "execute_enabled", "false");
        changed |= ensure(properties, "allowed_robot_uuids", "");
        changed |= ensure(properties, "max_requests_per_minute", "120");
        changed |= ensure(properties, "max_in_flight", "8");
        changed |= ensure(properties, "max_request_bytes", "65536");
        changed |= ensure(properties, "request_timeout_ms", "5000");
        if (changed) store(properties, configPath);

        String token = loadOrCreateToken(tokenPath);
        byte[] digest = sha256(token);

        Set<UUID> allowlist = parseAllowlist(properties.getProperty("allowed_robot_uuids", ""));
        return new RobosMcpConfig(
                Boolean.parseBoolean(properties.getProperty("enabled", "false").strip()),
                boundedInt(properties, "port", DEFAULT_PORT, 1024, 65535),
                Boolean.parseBoolean(properties.getProperty("read_enabled", "true").strip()),
                Boolean.parseBoolean(properties.getProperty("execute_enabled", "false").strip()),
                principal,
                allowlist,
                boundedInt(properties, "max_requests_per_minute", 120, 1, 600),
                boundedInt(properties, "max_in_flight", 8, 1, 16),
                boundedInt(properties, "max_request_bytes", 65_536, 1_024, 262_144),
                boundedInt(properties, "request_timeout_ms", 5_000, 250, 30_000),
                digest
        );
    }

    private static boolean ensure(Properties properties, String name, String defaultValue) {
        if (properties.getProperty(name) != null) return false;
        properties.setProperty(name, defaultValue);
        return true;
    }

    private static void store(Properties properties, Path path) throws IOException {
        try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            properties.store(writer, "RobOS MCP server configuration");
        }
    }

    private static String loadOrCreateToken(Path tokenPath) throws IOException {
        if (Files.notExists(tokenPath)) {
            String generated = generateToken();
            Files.writeString(tokenPath, generated + System.lineSeparator(), StandardCharsets.UTF_8);
            restrictTokenFile(tokenPath);
            ProgrammableRobot.LOGGER.info(
                    "[RobOS MCP] Generated a local bearer token in config/{}. Copy it before connecting a client.",
                    TOKEN_FILE);
            return generated;
        }

        String token = Files.readString(tokenPath, StandardCharsets.UTF_8).strip();
        if (token.length() < 40 || token.length() > 128) {
            token = generateToken();
            Files.writeString(tokenPath, token + System.lineSeparator(), StandardCharsets.UTF_8);
            ProgrammableRobot.LOGGER.warn(
                    "[RobOS MCP] The token file was empty or invalid. A new token was generated in config/{}.",
                    TOKEN_FILE);
        }
        restrictTokenFile(tokenPath);
        return token;
    }

    private static void restrictTokenFile(Path tokenPath) {
        try {
            Files.setPosixFilePermissions(tokenPath, EnumSet.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        } catch (UnsupportedOperationException | IOException ignored) {
            // Windows does not expose POSIX file permissions through this API.
        }
    }

    private static String generateToken() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] sha256(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static Set<UUID> parseAllowlist(String raw) {
        Set<UUID> result = new LinkedHashSet<>();
        if (raw == null || raw.isBlank()) return Set.of();
        for (String item : raw.split(",")) {
            if (result.size() >= MAX_ALLOWED_ROBOTS) {
                ProgrammableRobot.LOGGER.warn("[RobOS MCP] Robot allowlist is limited to {} UUIDs.",
                        MAX_ALLOWED_ROBOTS);
                break;
            }
            UUID uuid = parseUuid(item);
            if (uuid == null) {
                ProgrammableRobot.LOGGER.warn("[RobOS MCP] Ignoring an invalid UUID in allowed_robot_uuids.");
            } else {
                result.add(uuid);
            }
        }
        return Set.copyOf(result);
    }

    private static UUID parseUuid(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return UUID.fromString(value.strip());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static int boundedInt(Properties properties, String name, int fallback, int minimum, int maximum) {
        try {
            int value = Integer.parseInt(properties.getProperty(name, Integer.toString(fallback)).strip());
            if (value < minimum || value > maximum) throw new IllegalArgumentException();
            return value;
        } catch (RuntimeException exception) {
            ProgrammableRobot.LOGGER.warn(
                    "[RobOS MCP] Invalid {} value; using {} (allowed range {}..{}).",
                    name, fallback, minimum, maximum);
            return fallback;
        }
    }

    public boolean enabled() { return enabled; }
    public int port() { return port; }
    public boolean readEnabled() { return readEnabled; }
    public boolean executionEnabled() { return executionEnabled; }
    public UUID principalUuid() { return principalUuid; }
    public Set<UUID> allowedRobotUuids() { return allowedRobotUuids; }
    public boolean allowsRobot(UUID robotUuid) { return allowedRobotUuids.contains(robotUuid); }
    public int maxRequestsPerMinute() { return maxRequestsPerMinute; }
    public int maxInFlight() { return maxInFlight; }
    public int maxRequestBytes() { return maxRequestBytes; }
    public int requestTimeoutMillis() { return requestTimeoutMillis; }
    byte[] tokenDigest() { return tokenDigest.clone(); }
}
