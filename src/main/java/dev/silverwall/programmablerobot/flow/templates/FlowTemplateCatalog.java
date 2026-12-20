package dev.silverwall.programmablerobot.flow.templates;

import dev.silverwall.programmablerobot.flow.compiler.FlowCompilerOptions;
import dev.silverwall.programmablerobot.flow.model.FlowLimits;
import dev.silverwall.programmablerobot.flow.runtime.FlowExecutionService;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

/**
 * Whitelisted, bundled RobOS Flow templates.
 *
 * <p>Templates are ordinary .rflow resources. They are always parsed, validated and
 * compiled before being copied into a robot workspace.</p>
 */
public final class FlowTemplateCatalog {
    public record Template(String id, String title, String summary) {
        public Template {
            if (id == null || !id.matches("[a-z][a-z0-9-]{1,40}")) {
                throw new IllegalArgumentException("Invalid Flow template id");
            }
            if (title == null || title.isBlank()) throw new IllegalArgumentException("Template title is required");
            summary = summary == null ? "" : summary;
        }
    }

    private static final List<Template> TEMPLATES = List.of(
            new Template("patrol", "Patrol", "short perimeter sweep"),
            new Template("mining", "Mining", "mine the block in sight"),
            new Template("farming", "Farming", "harvest and replant"),
            new Template("inventory-return", "Inventory return", "deposit items into storage"),
            new Template("route", "Route", "move to editable coordinates"),
            new Template("recharge", "Recharge", "return to a charging station")
    );

    private FlowTemplateCatalog() { }

    public static List<Template> all() {
        return TEMPLATES;
    }

    public static Optional<Template> find(String id) {
        if (id == null) return Optional.empty();
        return TEMPLATES.stream().filter(template -> template.id().equals(id)).findFirst();
    }

    /**
     * Reads a whitelisted bundled template and refuses to return it unless the
     * exact document passes server-equivalent deserialization, validation and compilation.
     */
    public static String readDocument(String id) throws IOException {
        Template template = find(id).orElseThrow(() ->
                new IllegalArgumentException("Unknown Flow template: " + id));
        String resource = "/flows/templates/" + template.id() + ".rflow";
        try (InputStream input = FlowTemplateCatalog.class.getResourceAsStream(resource)) {
            if (input == null) throw new IOException("Missing bundled Flow template: " + template.id());
            byte[] bytes = input.readNBytes(1_048_577);
            if (bytes.length > 1_048_576) throw new IOException("Bundled Flow template exceeds 1 MiB");
            String document = new String(bytes, StandardCharsets.UTF_8);
            FlowExecutionService.prepare(document, FlowLimits.DEFAULT, FlowCompilerOptions.DEFAULT);
            return document;
        }
    }
}
