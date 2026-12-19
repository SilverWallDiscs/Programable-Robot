package dev.silverwall.programmablerobot.python;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.flow.compiler.FlowCompilerOptions;
import dev.silverwall.programmablerobot.flow.model.FlowLimits;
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
 * Server-wide Python pacing and RobOS Flow resource limits.
 * Loaded once at startup from config/programmable_robot.properties.
 */
public final class RobotExecutionConfig {
    private static final String FILE_NAME = "programmable_robot.properties";
    private static final String PROPERTY = "execution_delay_seconds";
    private static final String FLOW_LOOP_PROPERTY = "flow_max_loop_iterations";
    private static final String FLOW_NODES_PROPERTY = "flow_max_nodes";
    private static final String FLOW_PAYLOAD_PROPERTY = "flow_max_payload_bytes";
    private static final String FLOW_DECOMPRESSED_PROPERTY = "flow_max_decompressed_bytes";
    private static final String FLOW_DEPTH_PROPERTY = "flow_max_nesting_depth";
    private static final String FLOW_SOURCE_PROPERTY = "flow_max_generated_characters";

    private static final double DEFAULT_DELAY_SECONDS = 0.01D;
    private static final double MAX_DELAY_SECONDS = 10.0D;
    private static final int DEFAULT_FLOW_MAX_LOOP_ITERATIONS = 10_000;
    private static final int MAX_FLOW_MAX_LOOP_ITERATIONS = 1_000_000;
    private static final int DEFAULT_FLOW_MAX_NODES = 300;
    private static final int DEFAULT_FLOW_MAX_PAYLOAD_BYTES = 1_048_576;
    private static final int DEFAULT_FLOW_MAX_DECOMPRESSED_BYTES = 2_097_152;
    private static final int DEFAULT_FLOW_MAX_NESTING_DEPTH = 48;
    private static final int DEFAULT_FLOW_MAX_GENERATED_CHARACTERS = 32_000;

    private static final String DEFAULT_FILE = """
            # Programmable Robot server configuration
            # Minimum pause before each line of user Python code.
            # 0.01 = 10 ms per line (default); 1.0 = one second per line.
            # Set to 0 to disable automatic Python execution pacing.
            # Valid range: 0.0 to 10.0 seconds.
            execution_delay_seconds=0.01

            # Maximum total Flow loop iterations per robot run, including nested loops.
            # Valid range: 1 to 1000000. Lower values protect weaker servers.
            flow_max_loop_iterations=10000

            # Server-side RobOS Flow graph and compilation safety limits.
            # The payload limit cannot exceed the network packet's 1 MiB codec limit.
            flow_max_nodes=300
            flow_max_payload_bytes=1048576
            flow_max_decompressed_bytes=2097152
            flow_max_nesting_depth=48
            flow_max_generated_characters=32000
            """;

    private static volatile long lineDelayNanos =
            Math.round(DEFAULT_DELAY_SECONDS * 1_000_000_000D);
    private static volatile int flowMaxLoopIterations = DEFAULT_FLOW_MAX_LOOP_ITERATIONS;
    private static volatile FlowLimits flowLimits = FlowLimits.DEFAULT;
    private static volatile FlowCompilerOptions flowCompilerOptions = FlowCompilerOptions.DEFAULT;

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

            // Add options to config files from older releases without overwriting server choices.
            ensureProperty(path, properties, FLOW_LOOP_PROPERTY,
                    Integer.toString(DEFAULT_FLOW_MAX_LOOP_ITERATIONS),
                    "Maximum total Flow loop iterations per robot run (1..1000000).");
            ensureProperty(path, properties, FLOW_NODES_PROPERTY,
                    Integer.toString(DEFAULT_FLOW_MAX_NODES), "Maximum number of nodes in one workflow (1..300).");
            ensureProperty(path, properties, FLOW_PAYLOAD_PROPERTY,
                    Integer.toString(DEFAULT_FLOW_MAX_PAYLOAD_BYTES), "Maximum serialized .rflow payload bytes (1024..1048576).");
            ensureProperty(path, properties, FLOW_DECOMPRESSED_PROPERTY,
                    Integer.toString(DEFAULT_FLOW_MAX_DECOMPRESSED_BYTES), "Maximum decompressed .rflow bytes (at least the payload limit, at most 2097152).");
            ensureProperty(path, properties, FLOW_DEPTH_PROPERTY,
                    Integer.toString(DEFAULT_FLOW_MAX_NESTING_DEPTH), "Maximum nested control-flow depth (1..48).");
            ensureProperty(path, properties, FLOW_SOURCE_PROPERTY,
                    Integer.toString(DEFAULT_FLOW_MAX_GENERATED_CHARACTERS), "Maximum generated Python source characters (128..32000).");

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

            flowMaxLoopIterations = readBoundedInt(properties, FLOW_LOOP_PROPERTY,
                    DEFAULT_FLOW_MAX_LOOP_ITERATIONS, 1, MAX_FLOW_MAX_LOOP_ITERATIONS);

            int maxNodes = readBoundedInt(properties, FLOW_NODES_PROPERTY,
                    DEFAULT_FLOW_MAX_NODES, 1, DEFAULT_FLOW_MAX_NODES);
            int maxPayloadBytes = readBoundedInt(properties, FLOW_PAYLOAD_PROPERTY,
                    DEFAULT_FLOW_MAX_PAYLOAD_BYTES, 1_024, DEFAULT_FLOW_MAX_PAYLOAD_BYTES);
            int maxDecompressedBytes = readBoundedInt(properties, FLOW_DECOMPRESSED_PROPERTY,
                    Math.max(DEFAULT_FLOW_MAX_DECOMPRESSED_BYTES, maxPayloadBytes),
                    maxPayloadBytes, DEFAULT_FLOW_MAX_DECOMPRESSED_BYTES);
            int maxDepth = readBoundedInt(properties, FLOW_DEPTH_PROPERTY,
                    DEFAULT_FLOW_MAX_NESTING_DEPTH, 1, DEFAULT_FLOW_MAX_NESTING_DEPTH);
            int maxSourceCharacters = readBoundedInt(properties, FLOW_SOURCE_PROPERTY,
                    DEFAULT_FLOW_MAX_GENERATED_CHARACTERS, 128, DEFAULT_FLOW_MAX_GENERATED_CHARACTERS);

            flowLimits = new FlowLimits(maxNodes, maxPayloadBytes, maxDecompressedBytes);
            flowCompilerOptions = new FlowCompilerOptions(maxDepth, maxSourceCharacters);

            ProgrammableRobot.LOGGER.info(
                    "Robot execution config: line delay={}s, Flow loops={}, nodes={}, payload={}B, decompressed={}B, depth={}, generated={} chars",
                    lineDelayNanos / 1_000_000_000D, flowMaxLoopIterations, maxNodes, maxPayloadBytes,
                    maxDecompressedBytes, maxDepth, maxSourceCharacters);
        } catch (IOException exception) {
            lineDelayNanos = Math.round(DEFAULT_DELAY_SECONDS * 1_000_000_000D);
            flowMaxLoopIterations = DEFAULT_FLOW_MAX_LOOP_ITERATIONS;
            flowLimits = FlowLimits.DEFAULT;
            flowCompilerOptions = FlowCompilerOptions.DEFAULT;
            ProgrammableRobot.LOGGER.warn(
                    "Could not read config/{}. Using default Python pacing and RobOS Flow limits.", FILE_NAME, exception);
        }
    }

    private static void ensureProperty(Path path, Properties properties, String property,
                                       String defaultValue, String description) throws IOException {
        if (properties.getProperty(property) != null) return;
        Files.writeString(path, "\n# " + description + "\n" + property + "=" + defaultValue + "\n",
                StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        properties.setProperty(property, defaultValue);
    }

    private static int readBoundedInt(Properties properties, String property,
                                      int defaultValue, int minimum, int maximum) {
        try {
            int value = Integer.parseInt(properties.getProperty(property,
                    Integer.toString(defaultValue)).strip());
            if (value < minimum || value > maximum) {
                throw new IllegalArgumentException("Value must be between " + minimum + " and " + maximum);
            }
            return value;
        } catch (IllegalArgumentException exception) {
            ProgrammableRobot.LOGGER.warn("Invalid {} in config/{}. Using {}. {}",
                    property, FILE_NAME, defaultValue, exception.getMessage());
            return Math.max(minimum, Math.min(maximum, defaultValue));
        }
    }

    public static boolean isEnabled() {
        return lineDelayNanos > 0L;
    }

    public static int maxFlowLoopIterations() {
        return flowMaxLoopIterations;
    }

    public static FlowLimits flowLimits() {
        return flowLimits;
    }

    public static FlowCompilerOptions flowCompilerOptions() {
        return flowCompilerOptions;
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
