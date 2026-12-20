package dev.silverwall.programmablerobot.flow.serialization;

import dev.silverwall.programmablerobot.flow.model.Comment;
import dev.silverwall.programmablerobot.flow.model.Connection;
import dev.silverwall.programmablerobot.flow.model.FlowDataType;
import dev.silverwall.programmablerobot.flow.model.FlowLimits;
import dev.silverwall.programmablerobot.flow.model.Frame;
import dev.silverwall.programmablerobot.flow.model.Node;
import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.model.PortDirection;
import dev.silverwall.programmablerobot.flow.model.Variable;
import dev.silverwall.programmablerobot.flow.model.Workflow;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class FlowSerializer {
    public static final String V1_HEADER = "ROBOS_FLOW|1";
    public static final String V2_HEADER = "ROBOS_FLOW|2";
    private static final String COMPRESSED_V2_PREFIX = V2_HEADER + "\n" + FlowCompression.MARKER;
    private static final int COMPRESS_THRESHOLD_BYTES = 24_576;
    private FlowSerializer() { }

    public static String serialize(Workflow workflow) { return serialize(workflow, FlowLimits.DEFAULT); }

    public static String serialize(Workflow workflow, FlowLimits limits) {
        if (workflow == null) throw new IllegalArgumentException("Workflow cannot be null");
        if (workflow.nodes().size() > limits.maxNodes()) throw new IllegalArgumentException("Workflow exceeds the configured node limit");

        StringBuilder out = new StringBuilder(V2_HEADER).append('\n');
        out.append("META|").append(encode(workflow.id())).append('|').append(encode(workflow.name())).append('\n');
        for (Node node : workflow.nodes()) {
            out.append("NODE|").append(encode(node.id())).append('|').append(encode(node.typeId()))
                    .append('|').append(node.x()).append('|').append(node.y()).append('\n');
            for (Port port : node.ports()) {
                out.append("PORT|").append(encode(node.id())).append('|').append(encode(port.id()))
                        .append('|').append(port.direction().name()).append('|').append(port.dataType().name())
                        .append('|').append(port.isFlow()).append('|').append(encode(port.name()))
                        .append('|').append(port.required()).append('\n');
            }
            for (Map.Entry<String, String> parameter : node.parameters().entrySet()) {
                out.append("PARAM|").append(encode(node.id())).append('|').append(encode(parameter.getKey()))
                        .append('|').append(encode(parameter.getValue())).append('\n');
            }
        }
        for (Connection connection : workflow.connections()) {
            out.append("CONN|").append(encode(connection.fromNodeId())).append('|').append(encode(connection.outputPortId()))
                    .append('|').append(encode(connection.toNodeId())).append('|').append(encode(connection.inputPortId())).append('\n');
        }
        for (Variable variable : workflow.variables()) {
            out.append("VAR|").append(encode(variable.id())).append('|').append(encode(variable.name()))
                    .append('|').append(variable.dataType().name()).append('|').append(encode(variable.initialValue())).append('\n');
        }
        for (Comment comment : workflow.comments()) {
            out.append("COMMENT|").append(encode(comment.id())).append('|').append(comment.x()).append('|').append(comment.y())
                    .append('|').append(comment.width()).append('|').append(comment.height()).append('|')
                    .append(encode(comment.text())).append('|').append(comment.colorArgb()).append('\n');
        }
        for (Frame frame : workflow.frames()) {
            out.append("FRAME|").append(encode(frame.id())).append('|').append(encode(frame.title()))
                    .append('|').append(frame.x()).append('|').append(frame.y()).append('|')
                    .append(frame.width()).append('|').append(frame.height()).append('|')
                    .append(frame.colorArgb()).append('|').append(encodeIds(frame.nodeIds())).append('\n');
        }

        String result = out.toString();
        if (result.getBytes(StandardCharsets.UTF_8).length > limits.maxDecompressedBytes()) {
            throw new IllegalArgumentException("Serialized workflow exceeds the uncompressed size limit");
        }
        validateConnections(workflow);
        validateFrames(workflow);
        return result;
    }

    /** Stores plain text for small graphs and bounded GZIP/Base64 for larger ones. */
    public static String serializeForStorage(Workflow workflow) { return serializeForStorage(workflow, FlowLimits.DEFAULT); }

    public static String serializeForStorage(Workflow workflow, FlowLimits limits) {
        String plain = serialize(workflow, limits);
        String stored = plain;
        if (plain.getBytes(StandardCharsets.UTF_8).length > COMPRESS_THRESHOLD_BYTES) {
            String compressed = FlowCompression.compress(plain);
            String compact = COMPRESSED_V2_PREFIX + compressed.substring(FlowCompression.MARKER.length()) + "\n";
            if (compact.length() < plain.length()) stored = compact;
        }
        if (stored.getBytes(StandardCharsets.UTF_8).length > limits.maxSerializedBytes()) {
            throw new IllegalArgumentException("Workflow exceeds the stored size limit");
        }
        return stored;
    }

    public static Workflow deserialize(String source) { return deserialize(source, FlowLimits.DEFAULT); }

    public static Workflow deserialize(String source, FlowLimits limits) {
        if (source == null || source.isBlank()) throw new IllegalArgumentException("Workflow document is empty");
        if (source.getBytes(StandardCharsets.UTF_8).length > limits.maxSerializedBytes()) {
            throw new IllegalArgumentException("Workflow exceeds the stored size limit");
        }
        if (source.startsWith(COMPRESSED_V2_PREFIX)) {
            String encoded = source.substring(COMPRESSED_V2_PREFIX.length()).trim();
            source = FlowCompression.decompress(FlowCompression.MARKER + encoded, limits.maxDecompressedBytes());
        }
        String header = source.split("\\R", 2)[0];
        if (V1_HEADER.equals(header)) return FlowV1Migrator.migrate(source, limits);
        if (!V2_HEADER.equals(header)) throw new IllegalArgumentException("Unsupported RobOS Flow format");
        return parseV2(source, limits);
    }

    private static Workflow parseV2(String source, FlowLimits limits) {
        String workflowId = "workflow", workflowName = "Workflow";
        boolean metadataSeen = false;
        List<Node> nodes = new ArrayList<>();
        Map<String, Node> byId = new HashMap<>();
        List<Connection> connections = new ArrayList<>();
        List<Variable> variables = new ArrayList<>();
        List<Comment> comments = new ArrayList<>();
        List<Frame> frames = new ArrayList<>();

        String[] lines = source.split("\\R");
        for (int lineNumber = 1; lineNumber < lines.length; lineNumber++) {
            String line = lines[lineNumber];
            if (line.isBlank()) continue;
            String[] fields = line.split("\\|", -1);
            try {
                switch (fields[0]) {
                    case "META" -> {
                        requireFields(fields, 3, lineNumber);
                        if (metadataSeen) throw new IllegalArgumentException("Duplicate workflow metadata");
                        workflowId = decode(fields[1]);
                        workflowName = decode(fields[2]);
                        metadataSeen = true;
                    }
                    case "NODE" -> {
                        requireFields(fields, 5, lineNumber);
                        if (nodes.size() >= limits.maxNodes()) throw new IllegalArgumentException("Workflow exceeds the node limit");
                        Node node = new Node(decode(fields[1]), decode(fields[2]),
                                Integer.parseInt(fields[3]), Integer.parseInt(fields[4]));
                        if (byId.putIfAbsent(node.id(), node) != null) throw new IllegalArgumentException("Duplicate node id " + node.id());
                        nodes.add(node);
                    }
                    case "PORT" -> {
                        requireFields(fields, 8, lineNumber);
                        Node node = requireNode(byId, decode(fields[1]));
                        node.addPort(new Port(decode(fields[2]), decode(fields[6]),
                                PortDirection.valueOf(fields[3]), FlowDataType.valueOf(fields[4]),
                                Boolean.parseBoolean(fields[5]), Boolean.parseBoolean(fields[7])));
                    }
                    case "PARAM" -> {
                        requireFields(fields, 4, lineNumber);
                        Node node = requireNode(byId, decode(fields[1]));
                        String key = decode(fields[2]);
                        if (node.parameters().containsKey(key)) throw new IllegalArgumentException("Duplicate parameter " + key);
                        node.setParameter(key, decode(fields[3]));
                    }
                    case "CONN" -> {
                        requireFields(fields, 5, lineNumber);
                        connections.add(new Connection(decode(fields[1]), decode(fields[2]), decode(fields[3]), decode(fields[4])));
                    }
                    case "VAR" -> {
                        requireFields(fields, 5, lineNumber);
                        variables.add(new Variable(decode(fields[1]), decode(fields[2]), FlowDataType.valueOf(fields[3]), decode(fields[4])));
                    }
                    case "COMMENT" -> {
                        requireFields(fields, 8, lineNumber);
                        comments.add(new Comment(decode(fields[1]), Integer.parseInt(fields[2]), Integer.parseInt(fields[3]),
                                Integer.parseInt(fields[4]), Integer.parseInt(fields[5]), decode(fields[6]), Integer.parseInt(fields[7])));
                    }
                    case "FRAME" -> {
                        if (fields.length != 8 && fields.length != 9) {
                            throw new IllegalArgumentException("Expected 8 or 9 fields at line " + (lineNumber + 1));
                        }
                        List<String> nodeIds = fields.length == 9 ? decodeIds(fields[8]) : List.of();
                        frames.add(new Frame(decode(fields[1]), decode(fields[2]), Integer.parseInt(fields[3]),
                                Integer.parseInt(fields[4]), Integer.parseInt(fields[5]), Integer.parseInt(fields[6]),
                                Integer.parseInt(fields[7]), nodeIds));
                    }
                    default -> throw new IllegalArgumentException("Unknown record " + fields[0]);
                }
            } catch (RuntimeException exception) {
                throw new IllegalArgumentException("Invalid ROBOS_FLOW|2 record at line " + (lineNumber + 1)
                        + ": " + exception.getMessage(), exception);
            }
        }

        Workflow workflow = new Workflow(workflowId, workflowName);
        for (Node node : nodes) workflow.addNode(node);
        workflow.replaceConnections(connections);
        for (Variable variable : variables) workflow.addVariable(variable);
        for (Comment comment : comments) workflow.addComment(comment);
        for (Frame frame : frames) workflow.addFrame(frame);
        validateConnections(workflow);
        validateFrames(workflow);
        return workflow;
    }

    private static void validateConnections(Workflow workflow) {
        for (Connection edge : workflow.connections()) {
            Node source = workflow.findNode(edge.fromNodeId()), target = workflow.findNode(edge.toNodeId());
            if (source == null || target == null) throw new IllegalArgumentException("Connection references a missing node");
            Port output = source.findPort(edge.outputPortId()), input = target.findPort(edge.inputPortId());
            if (output == null || input == null) throw new IllegalArgumentException("Connection references a missing port");
            if (output.direction() != PortDirection.OUTPUT || input.direction() != PortDirection.INPUT) {
                throw new IllegalArgumentException("Connection must point from output to input");
            }
            if (!Port.canConnect(output, input)) {
                throw new IllegalArgumentException("Connection has incompatible port types");
            }
        }
    }
    private static void validateFrames(Workflow workflow) {
        for (Frame frame : workflow.frames()) {
            for (String nodeId : frame.nodeIds()) {
                if (workflow.findNode(nodeId) == null) {
                    throw new IllegalArgumentException("Frame references a missing node: " + nodeId);
                }
            }
        }
    }

    private static String encodeIds(List<String> ids) {
        List<String> encoded = new ArrayList<>();
        for (String id : ids) encoded.add(encode(id));
        return String.join(",", encoded);
    }

    private static List<String> decodeIds(String encoded) {
        if (encoded == null || encoded.isBlank()) return List.of();
        List<String> decoded = new ArrayList<>();
        for (String value : encoded.split(",", -1)) decoded.add(decode(value));
        return List.copyOf(decoded);
    }

    private static Node requireNode(Map<String, Node> byId, String id) {
        Node node = byId.get(id);
        if (node == null) throw new IllegalArgumentException("Record references an undeclared node: " + id);
        return node;
    }
    private static void requireFields(String[] fields, int count, int line) {
        if (fields.length != count) throw new IllegalArgumentException("Expected " + count + " fields at line " + (line + 1));
    }
    private static String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
    private static String decode(String value) {
        return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
    }
}
