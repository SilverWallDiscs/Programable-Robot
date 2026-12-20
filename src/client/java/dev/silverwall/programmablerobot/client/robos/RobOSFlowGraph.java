package dev.silverwall.programmablerobot.client.robos;

import dev.silverwall.programmablerobot.flow.compiler.FlowCompiler;
import dev.silverwall.programmablerobot.flow.model.Comment;
import dev.silverwall.programmablerobot.flow.model.Connection;
import dev.silverwall.programmablerobot.flow.model.FlowDataType;
import dev.silverwall.programmablerobot.flow.model.Frame;
import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.model.PortDirection;
import dev.silverwall.programmablerobot.flow.model.Variable;
import dev.silverwall.programmablerobot.flow.model.Workflow;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeRegistry;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;
import dev.silverwall.programmablerobot.flow.serialization.FlowSerializer;
import dev.silverwall.programmablerobot.flow.serialization.FlowPythonExport;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Client-side editing facade over the shared, versioned workflow model.
 * All schema, ports, parameters, variables, comments, frames and typed edges
 * are retained when the graph is edited and serialized.
 */
final class RobOSFlowGraph {
    static final int NODE_WIDTH = 208;
    static final int NODE_HEIGHT = 112;
    private static final int MAX_NODES = 300;
    private static final FlowNodeRegistry REGISTRY = FlowNodeRegistry.builtIns();

    record PortHit(Node node, Port port) { }
    record PortPosition(int x, int y) { }

    static final class Node {
        final String id;
        final String type;
        int x;
        int y;
        String value;
        String nextId;
        final List<Port> ports = new ArrayList<>();
        final Map<String, String> parameters = new LinkedHashMap<>();

        Node(String id, String type, int x, int y, List<Port> ports, Map<String, String> parameters) {
            this.id = id;
            this.type = type;
            this.x = x;
            this.y = y;
            if (ports != null) this.ports.addAll(ports);
            if (parameters != null) this.parameters.putAll(parameters);
            refreshLegacyValue();
        }

        String parameter(String key, String fallback) {
            return parameters.getOrDefault(key, fallback);
        }

        void setParameter(String key, String rawValue) {
            parameters.put(key, rawValue == null ? "" : rawValue);
            refreshLegacyValue();
        }

        Port findPort(String portId) {
            if (portId == null) return null;
            return ports.stream().filter(port -> port.id().equals(portId)).findFirst().orElse(null);
        }

        FlowNodeType definition() {
            return REGISTRY.find(type).orElse(null);
        }

        String displayValue() {
            if (type.equals("START")) return "Program entry";
            if (parameters.isEmpty()) return definition() == null ? type : definition().summary();
            return parameters.entrySet().stream()
                    .filter(entry -> !entry.getValue().isBlank())
                    .limit(2)
                    .map(entry -> entry.getKey() + ": " + entry.getValue())
                    .reduce((left, right) -> left + "  ·  " + right)
                    .orElse(definition() == null ? type : definition().summary());
        }

        private void refreshLegacyValue() {
            value = parameters.getOrDefault("value",
                    parameters.values().stream().findFirst().orElse(""));
        }

        dev.silverwall.programmablerobot.flow.model.Node toModel() {
            return new dev.silverwall.programmablerobot.flow.model.Node(id, type, x, y, ports, parameters);
        }
    }

    private final Workflow baseWorkflow;
    private final List<Node> nodes = new ArrayList<>();
    private final List<Connection> connections = new ArrayList<>();
    private final List<Comment> comments = new ArrayList<>();
    private final List<Frame> frames = new ArrayList<>();
    private final List<Variable> variables = new ArrayList<>();
    private final boolean migratedFromV1;
    private int nextId = 1;
    private int nextCommentId = 1;
    private int nextFrameId = 1;

    private RobOSFlowGraph(Workflow workflow, boolean migratedFromV1) {
        this.baseWorkflow = workflow.copy();
        this.migratedFromV1 = migratedFromV1;
        this.connections.addAll(workflow.connections());
        this.comments.addAll(workflow.comments());
        this.frames.addAll(workflow.frames());
        this.variables.addAll(workflow.variables());

        for (dev.silverwall.programmablerobot.flow.model.Node model : workflow.nodes()) {
            nodes.add(new Node(model.id(), model.typeId(), model.x(), model.y(),
                    model.ports(), model.parameters()));
            if (model.id().startsWith("node-")) {
                try {
                    nextId = Math.max(nextId, Integer.parseInt(model.id().substring(5)) + 1);
                } catch (NumberFormatException ignored) { }
            }
        }
        for (Connection edge : connections) {
            if ("next".equals(edge.outputPortId())) {
                Node source = find(edge.fromNodeId());
                if (source != null) source.nextId = edge.toNodeId();
            }
        }
        for (Comment comment : comments) {
            if (comment.id().startsWith("comment-")) {
                try { nextCommentId = Math.max(nextCommentId, Integer.parseInt(comment.id().substring(8)) + 1); }
                catch (NumberFormatException ignored) { }
            }
        }
        for (Frame frame : frames) {
            if (frame.id().startsWith("frame-")) {
                try { nextFrameId = Math.max(nextFrameId, Integer.parseInt(frame.id().substring(6)) + 1); }
                catch (NumberFormatException ignored) { }
            }
        }
    }

    static RobOSFlowGraph createDefault() {
        Workflow workflow = new Workflow("workflow", "Workflow");
        FlowNodeType start = REGISTRY.require("START");
        Map<String, String> parameters = new LinkedHashMap<>();
        for (FlowParameterDefinition parameter : start.parameters()) {
            parameters.put(parameter.id(), parameter.defaultValue());
        }
        workflow.addNode(new dev.silverwall.programmablerobot.flow.model.Node(
                "node-1", "START", 72, 72, start.ports(), parameters));
        RobOSFlowGraph graph = new RobOSFlowGraph(workflow, false);
        graph.nextId = 2;
        return graph;
    }

    static RobOSFlowGraph parse(String source) {
        if (source == null || source.isBlank()) return createDefault();
        boolean legacy = "ROBOS_FLOW|1".equals(source.split("\\R", 2)[0]);
        return new RobOSFlowGraph(FlowSerializer.deserialize(source), legacy);
    }

    static RobOSFlowGraph importPythonExport(String pythonSource) {
        return new RobOSFlowGraph(FlowPythonExport.importWorkflow(pythonSource), false);
    }

    String exportPythonContent() {
        return FlowPythonExport.export(generatePython(), toWorkflow(), 32_768);
    }

    boolean migratedFromV1() { return migratedFromV1; }
    List<Node> nodes() { return List.copyOf(nodes); }
    List<Connection> connections() { return List.copyOf(connections); }
    List<Comment> comments() { return List.copyOf(comments); }
    List<Frame> frames() { return List.copyOf(frames); }
    List<Variable> variables() { return List.copyOf(variables); }
    List<FlowNodeType> nodeTypes() { return REGISTRY.all(); }
    List<FlowNodeType> nodeTypes(FlowNodeCategory category) {
        return REGISTRY.all().stream().filter(type -> type.category() == category).toList();
    }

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

    PortHit portAt(int x, int y, int radius) {
        for (int n = nodes.size() - 1; n >= 0; n--) {
            Node node = nodes.get(n);
            for (Port port : node.ports) {
                PortPosition position = portPosition(node, port);
                if (Math.abs(x - position.x()) <= radius && Math.abs(y - position.y()) <= radius) {
                    return new PortHit(node, port);
                }
            }
        }
        return null;
    }

    PortPosition portPosition(Node node, Port port) {
        List<Port> sameSide = node.ports.stream()
                .filter(candidate -> candidate.direction() == port.direction()).toList();
        int index = sameSide.indexOf(port);
        int y = sameSide.size() == 1 ? NODE_HEIGHT / 2
                : 26 + index * (NODE_HEIGHT - 42) / Math.max(1, sameSide.size() - 1);
        return new PortPosition(port.direction() == PortDirection.INPUT ? 0 : NODE_WIDTH, y);
    }

    Node addNode(String type, int x, int y) {
        FlowNodeType definition = REGISTRY.find(type).orElse(null);
        if (definition == null || nodes.size() >= MAX_NODES) return null;
        if ("START".equals(type) && nodes.stream().anyMatch(node -> "START".equals(node.type))) return null;

        Map<String, String> parameters = new LinkedHashMap<>();
        for (FlowParameterDefinition parameter : definition.parameters()) {
            parameters.put(parameter.id(), parameter.defaultValue());
        }
        Node node = new Node("node-" + nextId++, type, Math.max(0, x), Math.max(0, y),
                definition.ports(), parameters);
        nodes.add(node);
        return node;
    }

    boolean connect(String sourceId, String targetId) {
        Node source = find(sourceId), target = find(targetId);
        if (source == null || target == null) return false;
        Port output = source.ports.stream().filter(port -> port.direction() == PortDirection.OUTPUT
                && port.isFlow()).findFirst().orElse(null);
        Port input = target.ports.stream().filter(port -> port.direction() == PortDirection.INPUT
                && port.isFlow()).findFirst().orElse(null);
        return output != null && input != null && connect(sourceId, output.id(), targetId, input.id());
    }

    boolean connect(String sourceId, String outputId, String targetId, String inputId) {
        Node source = find(sourceId), target = find(targetId);
        if (source == null || target == null || source == target) return false;
        Port output = source.findPort(outputId), input = target.findPort(inputId);
        if (!Port.canConnect(output, input)) return false;

        for (Connection edge : connections) {
            if (edge.fromNodeId().equals(sourceId) && edge.outputPortId().equals(outputId)
                    && edge.toNodeId().equals(targetId) && edge.inputPortId().equals(inputId)) return false;
        }
        if (input.isFlow() || input.required()) {
            connections.removeIf(edge -> edge.toNodeId().equals(targetId) && edge.inputPortId().equals(inputId));
        }
        if (output.isFlow()) {
            connections.removeIf(edge -> edge.fromNodeId().equals(sourceId) && edge.outputPortId().equals(outputId));
        }
        connections.add(new Connection(sourceId, outputId, targetId, inputId));
        if (output.isFlow() && "next".equals(outputId)) source.nextId = targetId;
        return true;
    }

    void disconnect(String nodeId) {
        connections.removeIf(edge -> edge.fromNodeId().equals(nodeId) || edge.toNodeId().equals(nodeId));
        Node node = find(nodeId);
        if (node != null) node.nextId = null;
    }

    boolean remove(String id) {
        Node node = find(id);
        if (node == null || node.type.equals("START")) return false;
        nodes.remove(node);
        connections.removeIf(edge -> edge.fromNodeId().equals(id) || edge.toNodeId().equals(id));
        for (int i = 0; i < frames.size(); i++) {
            Frame frame = frames.get(i);
            frames.set(i, frame.withNodeIds(frame.nodeIds().stream()
                    .filter(nodeId -> !nodeId.equals(id)).toList()));
        }
        for (Node other : nodes) {
            if (id.equals(other.nextId)) other.nextId = null;
        }
        return true;
    }

    void setParameter(String nodeId, String parameterId, String value) {
        Node node = find(nodeId);
        if (node == null || node.definition() == null ||
                node.definition().findParameter(parameterId) == null) return;
        node.setParameter(parameterId, value);
    }

    Node duplicate(String nodeId, int dx, int dy) {
        Node source = find(nodeId);
        if (source == null || source.type.equals("START") || nodes.size() >= MAX_NODES) return null;
        Node copy = new Node("node-" + nextId++, source.type,
                Math.max(0, Math.min(4096, source.x + dx)),
                Math.max(0, Math.min(4096, source.y + dy)),
                source.ports, source.parameters);
        nodes.add(copy);
        return copy;
    }

    List<Node> duplicateSelection(Set<String> selection, int dx, int dy) {
        if (selection == null || selection.isEmpty()) return List.of();
        List<Node> copies = new ArrayList<>();
        Map<String, String> ids = new HashMap<>();
        for (Node source : List.copyOf(nodes)) {
            if (!selection.contains(source.id) || source.type.equals("START") || nodes.size() >= MAX_NODES) continue;
            Node copy = duplicate(source.id, dx, dy);
            if (copy != null) {
                copies.add(copy);
                ids.put(source.id, copy.id);
            }
        }
        for (Connection edge : List.copyOf(connections)) {
            String from = ids.get(edge.fromNodeId());
            String to = ids.get(edge.toNodeId());
            if (from != null && to != null) connect(from, edge.outputPortId(), to, edge.inputPortId());
        }
        return List.copyOf(copies);
    }

    Comment addComment(int x, int y, String text) {
        Comment comment = new Comment("comment-" + nextCommentId++, x, y, 220, 84,
                text == null ? "Add your notes here." : text, 0xFFFFD36A);
        comments.add(comment);
        return comment;
    }

    Frame addFrameFor(Set<String> selection, String title) {
        if (selection == null || selection.isEmpty()) return null;
        List<Node> members = nodes.stream().filter(node -> selection.contains(node.id)).toList();
        if (members.isEmpty()) return null;
        int minX = members.stream().mapToInt(node -> node.x).min().orElse(0) - 24;
        int minY = members.stream().mapToInt(node -> node.y).min().orElse(0) - 36;
        int maxX = members.stream().mapToInt(node -> node.x + NODE_WIDTH).max().orElse(minX + 200) + 24;
        int maxY = members.stream().mapToInt(node -> node.y + NODE_HEIGHT).max().orElse(minY + 100) + 24;
        Frame frame = new Frame("frame-" + nextFrameId++, title == null ? "Group" : title,
                Math.max(0, minX), Math.max(0, minY), Math.max(100, maxX - minX),
                Math.max(80, maxY - minY), 0x663A819F, members.stream().map(node -> node.id).toList());
        frames.add(frame);
        return frame;
    }

    void cycleValue(String id) {
        Node node = find(id);
        if (node == null) return;
        FlowNodeType definition = node.definition();
        if (definition == null) return;
        for (FlowParameterDefinition parameter : definition.parameters()) {
            if (parameter.type() == dev.silverwall.programmablerobot.flow.registry.FlowParameterType.BOOLEAN) {
                node.setParameter(parameter.id(), Boolean.toString(!Boolean.parseBoolean(node.parameter(parameter.id(), "false"))));
                return;
            }
            if (parameter.type() == dev.silverwall.programmablerobot.flow.registry.FlowParameterType.ENUM
                    || parameter.type() == dev.silverwall.programmablerobot.flow.registry.FlowParameterType.DIRECTION) {
                List<String> options = parameter.options();
                if (!options.isEmpty()) {
                    int at = options.indexOf(node.parameter(parameter.id(), parameter.defaultValue()));
                    node.setParameter(parameter.id(), options.get((at + 1 + options.size()) % options.size()));
                    return;
                }
            }
            if (!parameter.id().equals("result") && !parameter.defaultValue().isBlank()) {
                node.setParameter(parameter.id(), parameter.defaultValue());
                return;
            }
        }
    }


    Comment findComment(String id) {
        if (id == null) return null;
        return comments.stream().filter(comment -> comment.id().equals(id)).findFirst().orElse(null);
    }

    Comment commentAt(int x, int y) {
        for (int i = comments.size() - 1; i >= 0; i--) {
            Comment comment = comments.get(i);
            if (x >= comment.x() && x <= comment.x() + comment.width()
                    && y >= comment.y() && y <= comment.y() + comment.height()) return comment;
        }
        return null;
    }

    boolean updateComment(String id, String text) {
        Comment old = findComment(id);
        if (old == null) return false;
        comments.set(comments.indexOf(old), new Comment(old.id(), old.x(), old.y(), old.width(),
                old.height(), text == null ? "" : text, old.colorArgb()));
        return true;
    }

    boolean removeComment(String id) {
        return comments.removeIf(comment -> comment.id().equals(id));
    }

    Frame findFrame(String id) {
        if (id == null) return null;
        return frames.stream().filter(frame -> frame.id().equals(id)).findFirst().orElse(null);
    }

    Frame frameAt(int x, int y) {
        for (int i = frames.size() - 1; i >= 0; i--) {
            Frame frame = frames.get(i);
            if (x >= frame.x() && x <= frame.x() + frame.width()
                    && y >= frame.y() && y <= frame.y() + frame.height()) return frame;
        }
        return null;
    }

    boolean updateFrameTitle(String id, String title) {
        Frame old = findFrame(id);
        if (old == null) return false;
        frames.set(frames.indexOf(old), new Frame(old.id(), title == null ? "" : title,
                old.x(), old.y(), old.width(), old.height(), old.colorArgb(), old.nodeIds()));
        return true;
    }

    boolean removeFrame(String id) {
        return frames.removeIf(frame -> frame.id().equals(id));
    }

    String copySelection(Set<String> selection) {
        if (selection == null || selection.isEmpty()) return "";
        List<Node> selected = nodes.stream().filter(node -> selection.contains(node.id)).toList();
        if (selected.isEmpty()) return "";
        Set<String> selectedIds = new HashSet<>();
        selected.forEach(node -> selectedIds.add(node.id));

        Workflow fragment = new Workflow("clipboard", "Flow selection");
        for (Variable variable : variables) fragment.addVariable(variable);
        for (Node node : selected) fragment.addNode(node.toModel());
        for (Connection edge : connections) {
            if (selectedIds.contains(edge.fromNodeId()) && selectedIds.contains(edge.toNodeId())) {
                fragment.addConnection(edge);
            }
        }

        int minX = selected.stream().mapToInt(node -> node.x).min().orElse(0);
        int minY = selected.stream().mapToInt(node -> node.y).min().orElse(0);
        int maxX = selected.stream().mapToInt(node -> node.x + NODE_WIDTH).max().orElse(minX);
        int maxY = selected.stream().mapToInt(node -> node.y + NODE_HEIGHT).max().orElse(minY);
        for (Comment comment : comments) {
            if (comment.x() + comment.width() >= minX && comment.x() <= maxX
                    && comment.y() + comment.height() >= minY && comment.y() <= maxY) {
                fragment.addComment(comment);
            }
        }
        for (Frame frame : frames) {
            List<String> members = frame.nodeIds().stream().filter(selectedIds::contains).toList();
            if (!members.isEmpty()) fragment.addFrame(frame.withNodeIds(members));
        }
        return FlowSerializer.serializeForStorage(fragment);
    }

    List<Node> pasteSelection(String serialized, int anchorX, int anchorY) {
        if (serialized == null || serialized.isBlank() || nodes.size() >= MAX_NODES) return List.of();
        Workflow fragment = FlowSerializer.deserialize(serialized);
        List<dev.silverwall.programmablerobot.flow.model.Node> sourceNodes = fragment.nodes();
        if (sourceNodes.isEmpty()) return List.of();

        int minX = sourceNodes.stream().mapToInt(dev.silverwall.programmablerobot.flow.model.Node::x).min().orElse(0);
        int minY = sourceNodes.stream().mapToInt(dev.silverwall.programmablerobot.flow.model.Node::y).min().orElse(0);
        int maxX = sourceNodes.stream().mapToInt(node -> node.x() + NODE_WIDTH).max().orElse(minX);
        int maxY = sourceNodes.stream().mapToInt(node -> node.y() + NODE_HEIGHT).max().orElse(minY);
        int dx = anchorX - (minX + maxX) / 2;
        int dy = anchorY - (minY + maxY) / 2;

        Map<String, String> ids = new LinkedHashMap<>();
        List<Node> pasted = new ArrayList<>();
        for (dev.silverwall.programmablerobot.flow.model.Node model : sourceNodes) {
            if (nodes.size() >= MAX_NODES) break;
            if ("START".equals(model.typeId()) && nodes.stream().anyMatch(node -> "START".equals(node.type))) continue;
            String newId = "node-" + nextId++;
            Node node = new Node(newId, model.typeId(),
                    Math.max(0, Math.min(4096, model.x() + dx)),
                    Math.max(0, Math.min(4096, model.y() + dy)),
                    model.ports(), model.parameters());
            nodes.add(node);
            pasted.add(node);
            ids.put(model.id(), newId);
        }

        for (Variable variable : fragment.variables()) {
            if (variables.stream().noneMatch(existing -> existing.id().equals(variable.id()))) {
                variables.add(variable);
            }
        }
        for (Connection edge : fragment.connections()) {
            String from = ids.get(edge.fromNodeId());
            String to = ids.get(edge.toNodeId());
            if (from != null && to != null) connect(from, edge.outputPortId(), to, edge.inputPortId());
        }
        for (Comment comment : fragment.comments()) {
            comments.add(new Comment("comment-" + nextCommentId++, Math.max(0, comment.x() + dx),
                    Math.max(0, comment.y() + dy), comment.width(), comment.height(),
                    comment.text(), comment.colorArgb()));
        }
        for (Frame frame : fragment.frames()) {
            List<String> members = frame.nodeIds().stream().map(ids::get)
                    .filter(java.util.Objects::nonNull).toList();
            if (!members.isEmpty()) {
                frames.add(new Frame("frame-" + nextFrameId++, frame.title(),
                        Math.max(0, frame.x() + dx), Math.max(0, frame.y() + dy),
                        frame.width(), frame.height(), frame.colorArgb(), members));
            }
        }
        return List.copyOf(pasted);
    }

    String serialize() {
        return FlowSerializer.serializeForStorage(toWorkflow());
    }

    Workflow toWorkflow() {
        Workflow result = new Workflow(baseWorkflow.id(), baseWorkflow.name());
        for (Variable variable : variables) result.addVariable(variable);
        for (Node node : nodes) result.addNode(node.toModel());
        result.replaceConnections(connections);
        for (Comment comment : comments) result.addComment(comment);
        Set<String> retained = new HashSet<>();
        for (Node node : nodes) retained.add(node.id);
        for (Frame frame : frames) {
            result.addFrame(frame.withNodeIds(frame.nodeIds().stream().filter(retained::contains).toList()));
        }
        return result;
    }

    String generatePython() {
        return new FlowCompiler().compile(toWorkflow()).source();
    }
}
