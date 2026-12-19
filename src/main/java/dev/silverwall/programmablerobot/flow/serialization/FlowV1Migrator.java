package dev.silverwall.programmablerobot.flow.serialization;

import dev.silverwall.programmablerobot.flow.model.Connection;
import dev.silverwall.programmablerobot.flow.model.FlowLimits;
import dev.silverwall.programmablerobot.flow.model.Node;
import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.model.Workflow;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class FlowV1Migrator {
    private FlowV1Migrator() { }
    private record LegacyNode(String id, String type, int x, int y, String value, String nextId) { }

    public static Workflow migrate(String source) { return migrate(source, FlowLimits.DEFAULT); }

    public static Workflow migrate(String source, FlowLimits limits) {
        String header = source == null ? "" : source.split("\\R", 2)[0];
        if (!"ROBOS_FLOW|1".equals(header)) {
            throw new IllegalArgumentException("Not a ROBOS_FLOW|1 document");
        }
        if (source.getBytes(StandardCharsets.UTF_8).length > limits.maxSerializedBytes()) {
            throw new IllegalArgumentException("Legacy workflow exceeds the configured size limit");
        }

        List<LegacyNode> legacyNodes = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (String line : source.split("\\R")) {
            if (!line.startsWith("NODE|") || legacyNodes.size() >= limits.maxNodes()) continue;
            String[] fields = line.split("\\|", -1);
            if (fields.length < 7) continue;
            try {
                String id = fields[1], type = fields[2];
                if (id.isBlank() || type.isBlank() || ids.contains(id)) continue;
                int x = clamp(Integer.parseInt(fields[3]), 0, 4096);
                int y = clamp(Integer.parseInt(fields[4]), 0, 4096);
                String value = new String(Base64.getUrlDecoder().decode(fields[5]), StandardCharsets.UTF_8);
                String nextId = fields[6].isBlank() ? null : fields[6];
                ids.add(id);
                legacyNodes.add(new LegacyNode(id, type, x, y, value, nextId));
            } catch (RuntimeException ignored) {
                // Retain the legacy parser's tolerant handling of malformed individual NODE records.
            }
        }

        int generatedId = 1;
        if (legacyNodes.stream().noneMatch(node -> node.type().equals("START"))) {
            while (ids.contains("node-" + generatedId)) generatedId++;
            String startId = "node-" + generatedId;
            legacyNodes.add(0, new LegacyNode(startId, "START", 18, 22, "Program starts", null));
            ids.add(startId);
        }

        Workflow workflow = new Workflow("workflow", "Workflow");
        for (LegacyNode old : legacyNodes) {
            List<Port> ports = old.type().equals("START")
                    ? List.of(Port.flowOutput("next", "Next"))
                    : List.of(Port.flowInput("in", "In", true), Port.flowOutput("next", "Next"));
            workflow.addNode(new Node(old.id(), old.type(), old.x(), old.y(), ports,
                    java.util.Map.of("value", old.value())));
        }
        for (LegacyNode old : legacyNodes) {
            if (old.nextId() != null && ids.contains(old.nextId())) {
                workflow.addConnection(new Connection(old.id(), "next", old.nextId(), "in"));
            }
        }
        return workflow;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
