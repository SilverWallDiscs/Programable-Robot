package dev.silverwall.programmablerobot.mcp;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Extracts the MCP process launcher from the mod JAR without loading its SDK
 * or Jetty dependencies into Minecraft's classloader.
 */
public final class RobotMcpCompanionInstaller {
    public static final String COMPANION_FILE = "robos-mcp-companion.jar";
    private static final String RESOURCE = "/META-INF/robos/" + COMPANION_FILE;
    private static final long MAX_COMPANION_BYTES = 128L * 1024L * 1024L;

    private RobotMcpCompanionInstaller() { }

    /** Install or refresh the bundled companion after the server starts. */
    public static synchronized void installBundled() {
        try (InputStream bundled = RobotMcpCompanionInstaller.class.getResourceAsStream(RESOURCE)) {
            if (bundled == null) {
                ProgrammableRobot.LOGGER.warn("Bundled RobOS MCP companion is unavailable (development runtime or incomplete mod JAR).");
                return;
            }
            Path installed = install(FabricLoader.getInstance().getConfigDir(), bundled);
            ProgrammableRobot.LOGGER.info("RobOS MCP companion is ready at {}.", installed.toAbsolutePath());
        } catch (IOException exception) {
            ProgrammableRobot.LOGGER.error("Could not extract the bundled RobOS MCP companion.", exception);
        }
    }

    static Path install(Path configDirectory, InputStream bundled) throws IOException {
        if (configDirectory == null || bundled == null) {
            throw new IllegalArgumentException("Config directory and bundled companion stream are required.");
        }

        Path directory = configDirectory.resolve(RobotMcpConfig.DIRECTORY).normalize();
        Files.createDirectories(directory);
        if (Files.isSymbolicLink(directory)) {
            throw new IOException("MCP companion directory must not be a symbolic link.");
        }

        Path target = directory.resolve(COMPANION_FILE);
        if (Files.isSymbolicLink(target)) {
            throw new IOException("MCP companion target must not be a symbolic link.");
        }
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)
                && !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("MCP companion target exists but is not a regular file.");
        }

        Path temporary = Files.createTempFile(directory, ".robos-mcp-companion-", ".tmp");
        try {
            MessageDigest bundledDigest = sha256();
            long total = 0L;
            try (InputStream input = new DigestInputStream(bundled, bundledDigest);
                 OutputStream output = Files.newOutputStream(temporary)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    total += read;
                    if (total > MAX_COMPANION_BYTES) {
                        throw new IOException("Bundled MCP companion exceeds the 128 MiB extraction limit.");
                    }
                    output.write(buffer, 0, read);
                }
            }
            if (total == 0L) {
                throw new IOException("Bundled MCP companion is empty.");
            }

            if (Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)
                    && MessageDigest.isEqual(bundledDigest.digest(), digest(target))) {
                return target;
            }

            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return target;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static byte[] digest(Path path) throws IOException {
        MessageDigest digest = sha256();
        try (InputStream input = Files.newInputStream(path);
             DigestInputStream stream = new DigestInputStream(input, digest)) {
            byte[] buffer = new byte[8192];
            while (stream.read(buffer) != -1) {
                // DigestInputStream updates the digest as bytes are consumed.
            }
        }
        return digest.digest();
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }
}
