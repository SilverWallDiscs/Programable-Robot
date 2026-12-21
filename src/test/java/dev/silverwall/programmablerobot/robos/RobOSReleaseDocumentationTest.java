package dev.silverwall.programmablerobot.robos;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertTrue;

final class RobOSReleaseDocumentationTest {
    @Test
    void readmeCompatibilityRequirementsMatchTheBuildConfiguration() throws IOException {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(Path.of("gradle.properties"))) {
            properties.load(reader);
        }
        String readme = Files.readString(Path.of("README.md"));
        String descriptor = Files.readString(Path.of("src/main/resources/fabric.mod.json"));

        assertTrue(readme.contains("Minecraft " + properties.getProperty("minecraft_version")));
        assertTrue(readme.contains("Fabric Loader " + properties.getProperty("loader_version")));
        assertTrue(readme.contains("Fabric API " + properties.getProperty("fabric_api_version")));
        assertTrue(readme.contains("Java 25"));
        assertTrue(descriptor.contains("~" + properties.getProperty("minecraft_version")));
        assertTrue(descriptor.contains(">=" + properties.getProperty("loader_version")));
    }

    @Test
    void releaseNotesAndValidationMatrixStayVersionScopedAndExplicitAboutManualGates()
            throws IOException {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(Path.of("gradle.properties"))) {
            properties.load(reader);
        }
        String version = properties.getProperty("mod_version");
        String changelog = Files.readString(Path.of("CHANGELOG.md"));
        String matrix = Files.readString(Path.of("docs/robos/release-validation.md"));
        String normalizedMatrix = matrix.toLowerCase(Locale.ROOT);

        assertTrue(changelog.contains("## [" + version + "] — Unreleased"));
        assertTrue(normalizedMatrix.contains("automated coverage"));
        assertTrue(normalizedMatrix.contains("manual in-game release gates"));
        assertTrue(normalizedMatrix.contains("documentation"));
        assertTrue(normalizedMatrix.contains("minesweeper"));
        assertTrue(normalizedMatrix.contains("snake"));
        assertTrue(normalizedMatrix.contains("phase 7 dependency"));
        assertTrue(normalizedMatrix.contains("now implemented as client-only robos applications"));
        assertTrue(normalizedMatrix.contains("remain subject to in-game verification"));
        assertTrue(normalizedMatrix.contains("explicitly unverified client behavior"));
        assertTrue(normalizedMatrix.contains("phase 8"));
    }
}
