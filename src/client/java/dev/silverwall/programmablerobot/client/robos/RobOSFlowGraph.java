package dev.silverwall.programmablerobot.client.robos;

import dev.silverwall.programmablerobot.flow.model.Connection;
import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.model.Workflow;
import dev.silverwall.programmablerobot.flow.serialization.FlowSerializer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Compatibility facade for the existing RobOSScreen linear renderer. */
final class RobOSFlowGraph {
    static final int NODE_WIDTH = 154;
    static final int NODE_HEIGHT = 74;
    private static final int MAX_NODES = 300;

    static final class Node {
        final String id;
        final String type;
        int x;
        int y;
        String value;
        String nextId;
        Node(String id, String type, int x, int y, String value, String nextId) {
            this.id = id; this.type = type; this.x = x; this.y = y;
            this.value = value == null ? "" : value; this.nextId = nextId;
        }
    }

    private final Workflow baseWorkflow;
    private final List<Node> nodes = new ArrayList<>();
    private final boolean migratedFromV1;
    private int nextId = 1;

    private RobOSFlowGraph(Workflow workflow, boolean migratedFromV1) {
        this.baseWorkflow = workflow.copy();
        this.migratedFromV1 = migratedFromV1;
        for (dev.silverwall.programmablerobot.flow.model.Node modelNode : workflow.nodes()) {
            String next = workflow.connections().stream()
                    .filter(edge -> edge.fromNodeId().equals(modelNode.id()) && edge.outputPortId().equals("next"))
                    .map(Connection::toNodeId).findFirst().orElse(null);
            nodes.add(new Node(modelNode.id(), modelNode.typeId(), modelNode.x(), modelNode.y(),
                    modelNode.parameter("value", ""), next));
            if (modelNode.id().startsWith("node-")) {
                try { nextId = Math.max(nextId, Integer.parseInt(modelNode.id().substring(5)) + 1); }
                catch (NumberFormatException ignored) { }
            }
        }
    }

    static RobOSFlowGraph createDefault() {
        Workflow workflow = new Workflow("workflow", "Workflow");
        workflow.addNode(new dev.silverwall.programmablerobot.flow.model.Node("node-1", "START", 72, 72,
                List.of(Port.flowOutput("next", "Next")), java.util.Map.of("value", "Program starts")));
        RobOSFlowGraph graph = new RobOSFlowGraph(workflow, false);
        graph.nextId = 2;
        return graph;
    }

    static RobOSFlowGraph parse(String source) {
        if (source == null || source.isBlank()) return createDefault();
        boolean legacy = source.startsWith("ROBOS_FLOW|1\n") || source.equals("ROBOS_FLOW|1");
        return new RobOSFlowGraph(FlowSerializer.deserialize(source), legacy);
    }

    boolean migratedFromV1() { return migratedFromV1; }
    List<Node> nodes() { return List.copyOf(nodes); }
    Node find(String id) {
        if (id == null) return null;
        for (Node node : nodes) if (node.id.equals(id)) return node;
        return null;
    }
    Node nodeAt(int x, int y) {
        for (int i = nodes.size() - 1; i >= 0; i--) {
            Node node = nodes.get(i);
            if (x >= node.x && x < node.x + NODE_WIDTH && y >= node.y && y < node.y + NODE_HEIGHT) return node;
        }
        return null;
    }
    Node addNode(String type, int x, int y) {
        String safe = allowed(type) && !type.equals("START") ? type : "MOVE";
        if (nodes.size() >= MAX_NODES) return nodes.get(nodes.size() - 1);
        Node node = new Node("node-" + nextId++, safe, Math.max(0, x), Math.max(0, y), defaultValue(safe), null);
        nodes.add(node);
        return node;
    }
    boolean connect(String sourceId, String targetId) {
        Node source = find(sourceId), target = find(targetId);
        if (source == null || target == null || source == target || target.type.equals("START")) return false;
        Node cursor = target;
        Set<String> seen = new HashSet<>();
        while (cursor != null && seen.add(cursor.id)) {
            if (cursor.id.equals(sourceId)) return false;
            cursor = find(cursor.nextId);
        }
        for (Node node : nodes) if (node != source && targetId.equals(node.nextId)) node.nextId = null;
        source.nextId = targetId;
        return true;
    }
    boolean remove(String id) {
        Node node = find(id);
        if (node == null || node.type.equals("START")) return false;
        nodes.remove(node);
        for (Node other : nodes) if (id.equals(other.nextId)) other.nextId = null;
        return true;
    }
    void cycleValue(String id) {
        Node node = find(id);
        if (node == null) return;
        switch (node.type) {
            case "MOVE" -> node.value = switch (node.value) {
                case "forward" -> "backward"; case "backward" -> "left"; case "left" -> "right"; default -> "forward";
            };
            case "WAIT" -> {
                double value = 1.0;
                try { value = Double.parseDouble(node.value); } catch (NumberFormatException ignored) { }
                value = value >= 10.0 ? 0.5 : value + 0.5;
                node.value = String.format(java.util.Locale.ROOT, "%.1f", value);
            }
            case "LOOK" -> node.value = switch (node.value) {
                case "north" -> "east"; case "east" -> "south"; case "south" -> "west"; default -> "north";
            };
            case "SAY" -> node.value = switch (node.value) {
                case "Hello from RobOS!" -> "Task complete!";
                case "Task complete!" -> "I need a charge.";
                default -> "Hello from RobOS!";
            };
            default -> { }
        }
    }

    String serialize() { return FlowSerializer.serializeForStorage(toWorkflow()); }

    Workflow toWorkflow() {
        Workflow result = baseWorkflow.copy();
        Set<String> retained = new HashSet<>();
        for (Node node : nodes) retained.add(node.id);
        for (dev.silverwall.programmablerobot.flow.model.Node original : baseWorkflow.nodes()) {
            if (!retained.contains(original.id())) result.removeNode(original.id());
        }
        for (Node legacy : nodes) {
            dev.silverwall.programmablerobot.flow.model.Node model = result.editNode(legacy.id);
            if (model == null) {
                model = new dev.silverwall.programmablerobot.flow.model.Node(legacy.id, legacy.type, legacy.x, legacy.y);
                result.addNode(model);
                model = result.editNode(legacy.id);
            }
            model.setPosition(legacy.x, legacy.y);
            if (isLegacyType(legacy.type)) {
                model.setParameter("value", legacy.value);
                ensureLinearPorts(model, legacy.type);
            }
        }
        List<Connection> edges = new ArrayList<>();
        for (Connection edge : result.connections()) {
            Node from = find(edge.fromNodeId()), to = find(edge.toNodeId());
            boolean oldLinear = from != null && to != null && isLegacyType(from.type) && isLegacyType(to.type)
                    && edge.outputPortId().equals("next") && edge.inputPortId().equals("in");
            if (!oldLinear) edges.add(edge);
        }
        for (Node from : nodes) {
            Node to = find(from.nextId);
            if (isLegacyType(from.type) && to != null && isLegacyType(to.type)) {
                edges.add(new Connection(from.id, "next", to.id, "in"));
            }
        }
        result.replaceConnections(edges);
        return result;
    }

    String generatePython() {
        Node current = nodes.stream().filter(node -> node.type.equals("START")).findFirst()
                .orElseThrow(() -> new IllegalStateException("WORKFLOW NEEDS A START NODE"));
        StringBuilder python = new StringBuilder("# Generated by RobOS Flow\n");
        Set<String> seen = new HashSet<>();
        int count = 0;
        while (current != null) {
            if (!seen.add(current.id)) throw new IllegalStateException("CONNECTION LOOP DETECTED");
            if (++count > MAX_NODES) throw new IllegalStateException("WORKFLOW IS TOO LONG");
            switch (current.type) {
                case "MOVE" -> python.append("move(\"").append(escape(current.value)).append("\")\n");
                case "WAIT" -> python.append("sleep(").append(validSeconds(current.value)).append(")\n");
                case "BREAK" -> python.append("break_block()\n");
                case "LOOK" -> python.append("look(\"").append(escape(current.value)).append("\")\n");
                case "USE" -> python.append("use()\n");
                case "SAY" -> python.append("say(\"").append(escape(current.value)).append("\")\n");
                default -> { }
            }
            current = find(current.nextId);
        }
        if (python.length() > 32_000) throw new IllegalStateException("GENERATED PROGRAM IS TOO LARGE");
        return python.toString();
    }

    private static void ensureLinearPorts(dev.silverwall.programmablerobot.flow.model.Node node, String type) {
        List<Port> ports = new ArrayList<>(node.ports());
        if (!type.equals("START") && ports.stream().noneMatch(port -> port.id().equals("in"))) {
            ports.add(Port.flowInput("in", "In", true));
        }
        if (ports.stream().noneMatch(port -> port.id().equals("next"))) ports.add(Port.flowOutput("next", "Next"));
        node.replacePorts(ports);
    }
    private static boolean isLegacyType(String type) {
        return "START".equals(type) || "MOVE".equals(type) || "WAIT".equals(type)
                || "BREAK".equals(type) || "LOOK".equals(type) || "USE".equals(type) || "SAY".equals(type);
    }
    private static String validSeconds(String value) {
        try {
            double seconds = Double.parseDouble(value);
            if (!Double.isFinite(seconds)) return "1.0";
            return Double.toString(Math.max(0.0, Math.min(30.0, seconds)));
        } catch (NumberFormatException ignored) { return "1.0"; }
    }
    private static String escape(String value) {
        if (value == null) return "";
        String safe = value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\r", " ").replace("\n", " ");
        return safe.substring(0, Math.min(500, safe.length()));
    }
    private static String defaultValue(String type) {
        return switch (type) {
            case "MOVE" -> "forward"; case "WAIT" -> "1.0"; case "LOOK" -> "north";
            case "SAY" -> "Hello from RobOS!"; default -> "";
        };
    }
    private static boolean allowed(String type) {
        return "START".equals(type) || "MOVE".equals(type) || "WAIT".equals(type)
                || "BREAK".equals(type) || "LOOK".equals(type) || "USE".equals(type) || "SAY".equals(type);
    }
}
