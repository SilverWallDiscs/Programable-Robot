package dev.silverwall.programmablerobot.python;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/**
 * Server-wide Python source-line pacing.
 *
 * Loaded once at startup from config/programmable_robot.properties.
 * A value of zero disables the automatic pause.
 */
public final class RobotExecutionConfig {
    private static final String FILE_NAME = "programmable_robot.properties";
    private static final String PROPERTY = "execution_delay_seconds";
    private static final double DEFAULT_DELAY_SECONDS = 0.01D;
    private static final double MAX_DELAY_SECONDS = 10.0D;
    private static final String DEFAULT_FILE = """
            # Programmable Robot server configuration
            # Minimum pause before each line of user Python code.
            # 0.01 = 10 ms per line (default); 1.0 = one second per line.
            # Set to 0 to disable automatic Python execution pacing.
            # Valid range: 0.0 to 10.0 seconds.
            execution_delay_seconds=0.01
            """;

    private static volatile long lineDelayNanos =
            Math.round(DEFAULT_DELAY_SECONDS * 1_000_000_000D);

    private RobotExecutionConfig() {}

    public static synchronized void load() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
        Properties properties = new Properties();

        try {
            Files.createDirectories(path.getParent());
            if (Files.notExists(path)) {
                Files.writeString(path, DEFAULT_FILE, StandardCharsets.UTF_8);
            }

            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                properties.load(reader);
            }

            String configured = properties.getProperty(PROPERTY,
                    Double.toString(DEFAULT_DELAY_SECONDS)).strip();
            double seconds;
            try {
                seconds = Double.parseDouble(configured);
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("Not a number: " + configured, exception);
            }

            if (!Double.isFinite(seconds) || seconds < 0.0D || seconds > MAX_DELAY_SECONDS) {
                throw new IllegalArgumentException("Value must be between 0.0 and " +
                        MAX_DELAY_SECONDS + " seconds");
            }

            lineDelayNanos = Math.round(seconds * 1_000_000_000D);
            ProgrammableRobot.LOGGER.info(
                    "Python execution line delay: {} seconds (config/{})", seconds, FILE_NAME);
        } catch (IllegalArgumentException exception) {
            lineDelayNanos = Math.round(DEFAULT_DELAY_SECONDS * 1_000_000_000D);
            ProgrammableRobot.LOGGER.warn(
                    "Invalid {} in config/{}. Using the default {} seconds. {}",
                    PROPERTY, FILE_NAME, DEFAULT_DELAY_SECONDS, exception.getMessage());
        } catch (IOException exception) {
            lineDelayNanos = Math.round(DEFAULT_DELAY_SECONDS * 1_000_000_000D);
            ProgrammableRobot.LOGGER.warn(
                    "Could not read config/{}. Using the default {} seconds.",
                    FILE_NAME, DEFAULT_DELAY_SECONDS, exception);
        }
    }

    public static boolean isEnabled() {
        return lineDelayNanos > 0L;
    }

    static void pauseForLine() {
        long delay = lineDelayNanos;
        if (delay <= 0L) return;
        try {
            TimeUnit.NANOSECONDS.sleep(delay);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
