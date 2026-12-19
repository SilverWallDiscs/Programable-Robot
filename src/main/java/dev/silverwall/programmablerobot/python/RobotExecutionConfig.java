package dev.silverwall.programmablerobot.python;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/**
 * Server-wide Python source-line pacing and Flow loop protection.
 * Loaded once at startup from config/programmable_robot.properties.
 */
public final class RobotExecutionConfig {
    private static final String FILE_NAME = "programmable_robot.properties";
    private static final String PROPERTY = "execution_delay_seconds";
    private static final String FLOW_LOOP_PROPERTY = "flow_max_loop_iterations";
    private static final double DEFAULT_DELAY_SECONDS = 0.01D;
    private static final double MAX_DELAY_SECONDS = 10.0D;
    private static final int DEFAULT_FLOW_MAX_LOOP_ITERATIONS = 10_000;
    private static final int MAX_FLOW_MAX_LOOP_ITERATIONS = 1_000_000;
    private static final String DEFAULT_FILE = """
            # Programmable Robot server configuration
            # Minimum pause before each line of user Python code.
            # 0.01 = 10 ms per line (default); 1.0 = one second per line.
            # Set to 0 to disable automatic Python execution pacing.
            # Valid range: 0.0 to 10.0 seconds.
            execution_delay_seconds=0.01

            # Maximum total Flow loop iterations per robot run, including nested loops.
            # This budget is shared by all Repeat and While nodes in one execution.
            # Valid range: 1 to 1000000. Lower values protect weaker servers.
            flow_max_loop_iterations=10000
            """;

    private static volatile long lineDelayNanos =
            Math.round(DEFAULT_DELAY_SECONDS * 1_000_000_000D);
    private static volatile int flowMaxLoopIterations = DEFAULT_FLOW_MAX_LOOP_ITERATIONS;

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

            // Upgrade config files created before Flow loop protection was introduced.
            if (properties.getProperty(FLOW_LOOP_PROPERTY) == null) {
                Files.writeString(path,
                        "\\n# Maximum total Flow loop iterations per robot run, including nested loops.\\n"
                                + "# Valid range: 1 to 1000000.\\n" + FLOW_LOOP_PROPERTY + "=10000\\n",
                        StandardCharsets.UTF_8, StandardOpenOption.APPEND);
                properties.setProperty(FLOW_LOOP_PROPERTY, Integer.toString(DEFAULT_FLOW_MAX_LOOP_ITERATIONS));
            }

            String configuredDelay = properties.getProperty(PROPERTY,
                    Double.toString(DEFAULT_DELAY_SECONDS)).strip();
            try {
                double seconds = Double.parseDouble(configuredDelay);
                if (!Double.isFinite(seconds) || seconds < 0.0D || seconds > MAX_DELAY_SECONDS) {
                    throw new IllegalArgumentException("Value must be between 0.0 and " + MAX_DELAY_SECONDS + " seconds");
                }
                lineDelayNanos = Math.round(seconds * 1_000_000_000D);
            } catch (IllegalArgumentException exception) {
                lineDelayNanos = Math.round(DEFAULT_DELAY_SECONDS * 1_000_000_000D);
                ProgrammableRobot.LOGGER.warn("Invalid {} in config/{}. Using {} seconds. {}",
                        PROPERTY, FILE_NAME, DEFAULT_DELAY_SECONDS, exception.getMessage());
            }

            String configuredLoopLimit = properties.getProperty(FLOW_LOOP_PROPERTY,
                    Integer.toString(DEFAULT_FLOW_MAX_LOOP_ITERATIONS)).strip();
            try {
                int iterations = Integer.parseInt(configuredLoopLimit);
                if (iterations < 1 || iterations > MAX_FLOW_MAX_LOOP_ITERATIONS) {
                    throw new IllegalArgumentException("Value must be between 1 and " + MAX_FLOW_MAX_LOOP_ITERATIONS);
                }
                flowMaxLoopIterations = iterations;
            } catch (IllegalArgumentException exception) {
                flowMaxLoopIterations = DEFAULT_FLOW_MAX_LOOP_ITERATIONS;
                ProgrammableRobot.LOGGER.warn("Invalid {} in config/{}. Using {} iterations. {}",
                        FLOW_LOOP_PROPERTY, FILE_NAME, DEFAULT_FLOW_MAX_LOOP_ITERATIONS, exception.getMessage());
            }

            ProgrammableRobot.LOGGER.info(
                    "Python execution line delay: {} seconds; Flow loop limit: {} iterations (config/{})",
                    lineDelayNanos / 1_000_000_000D, flowMaxLoopIterations, FILE_NAME);
        } catch (IOException exception) {
            lineDelayNanos = Math.round(DEFAULT_DELAY_SECONDS * 1_000_000_000D);
            flowMaxLoopIterations = DEFAULT_FLOW_MAX_LOOP_ITERATIONS;
            ProgrammableRobot.LOGGER.warn(
                    "Could not read config/{}. Using default Python pacing and Flow loop limit.", FILE_NAME, exception);
        }
    }

    public static boolean isEnabled() {
        return lineDelayNanos > 0L;
    }

    public static int maxFlowLoopIterations() {
        return flowMaxLoopIterations;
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
