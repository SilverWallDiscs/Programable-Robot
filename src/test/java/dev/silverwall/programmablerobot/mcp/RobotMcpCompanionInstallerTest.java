package dev.silverwall.programmablerobot.mcp;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class RobotMcpCompanionInstallerTest {
    @TempDir
    Path configDirectory;

    @Test
    void extractsCompanionIntoMcpConfigDirectory() throws Exception {
        byte[] jarPayload = "standalone-mcp-companion-jar".getBytes(StandardCharsets.UTF_8);

        Path installed = RobotMcpCompanionInstaller.install(
                configDirectory, new ByteArrayInputStream(jarPayload));

        assertEquals(configDirectory.resolve(RobotMcpConfig.DIRECTORY)
                .resolve(RobotMcpCompanionInstaller.COMPANION_FILE), installed);
        assertArrayEquals(jarPayload, Files.readAllBytes(installed));
    }

    @Test
    void refreshesExtractedCompanionWhenBundledPayloadChanges() throws Exception {
        byte[] oldPayload = "old-companion".getBytes(StandardCharsets.UTF_8);
        byte[] newPayload = "updated-companion".getBytes(StandardCharsets.UTF_8);
        Path installed = RobotMcpCompanionInstaller.install(
                configDirectory, new ByteArrayInputStream(oldPayload));

        RobotMcpCompanionInstaller.install(configDirectory, new ByteArrayInputStream(newPayload));

        assertArrayEquals(newPayload, Files.readAllBytes(installed));
    }

    @Test
    void rejectsAnEmptyCompanionPayload() {
        assertThrows(java.io.IOException.class, () -> RobotMcpCompanionInstaller.install(
                configDirectory, new ByteArrayInputStream(new byte[0])));
    }
}
