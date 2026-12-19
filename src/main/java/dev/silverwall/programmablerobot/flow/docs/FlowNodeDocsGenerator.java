package dev.silverwall.programmablerobot.flow.docs;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeRegistry;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Command-line entry point used by the Gradle documentation tasks. */
public final class FlowNodeDocsGenerator {
    private FlowNodeDocsGenerator() { }

    public static void main(String[] args) throws IOException {
        boolean checkOnly = args.length == 2 && "--check".equals(args[0]);
        if ((!checkOnly && args.length != 1) || (checkOnly && args.length != 2)) {
            throw new IllegalArgumentException("Usage: FlowNodeDocsGenerator [--check] <output-path>");
        }

        Path output = Path.of(args[checkOnly ? 1 : 0]);
        String expected = FlowNodeDocumentation.renderMarkdown(FlowNodeRegistry.builtIns());
        if (checkOnly) {
            if (!Files.isRegularFile(output)) {
                throw new IllegalStateException("Generated Flow node documentation is missing: " + output);
            }
            String actual = Files.readString(output, StandardCharsets.UTF_8);
            if (!actual.equals(expected)) {
                throw new IllegalStateException("Flow node documentation is out of date. Run generateFlowNodeDocs.");
            }
            System.out.println("FLOW_NODE_DOCS_OK " + output);
            return;
        }

        Path parent = output.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Files.writeString(output, expected, StandardCharsets.UTF_8);
        System.out.println("FLOW_NODE_DOCS_GENERATED " + output);
    }
}
