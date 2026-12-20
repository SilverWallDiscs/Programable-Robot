package dev.silverwall.programmablerobot.flow.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public final class Workflow {
    private final String id;
    private String name;
    private final List<Node> nodes = new ArrayList<>();
    private final List<Connection> connections = new ArrayList<>();
    private final List<Variable> variables = new ArrayList<>();
    private final List<Comment> comments = new ArrayList<>();
    private final List<Frame> frames = new ArrayList<>();

    public Workflow(String id, String name) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Workflow id cannot be blank");
        this.id = id;
        this.name = name == null || name.isBlank() ? "Workflow" : name;
    }

    public String id() { return id; }
    public String name() { return name; }
    public void setName(String name) { this.name = name == null || name.isBlank() ? "Workflow" : name; }
    public List<Node> nodes() { return nodes.stream().map(Node::copy).toList(); }
    public List<Connection> connections() { return List.copyOf(connections); }
    public List<Variable> variables() { return List.copyOf(variables); }
    public List<Comment> comments() { return List.copyOf(comments); }
    public List<Frame> frames() { return List.copyOf(frames); }

    public Node findNode(String nodeId) {
        if (nodeId == null) return null;
        for (Node node : nodes) if (node.id().equals(nodeId)) return node;
        return null;
    }
    public Node editNode(String nodeId) {
        if (nodeId == null) return null;
        for (Node node : nodes) if (node.id().equals(nodeId)) return node;
        return null;
    }
    public void addNode(Node node) {
        if (node == null) throw new IllegalArgumentException("Node cannot be null");
        if (findNode(node.id()) != null) throw new IllegalArgumentException("Duplicate node id '" + node.id() + "'");
        nodes.add(node.copy());
    }
    public void removeNode(String nodeId) {
        nodes.removeIf(node -> node.id().equals(nodeId));
        connections.removeIf(edge -> edge.fromNodeId().equals(nodeId) || edge.toNodeId().equals(nodeId));
        for (int index = 0; index < frames.size(); index++) {
            frames.set(index, frames.get(index).withoutNode(nodeId));
        }
    }
    public void replaceConnections(Collection<Connection> replacement) {
        connections.clear();
        if (replacement != null) connections.addAll(replacement);
    }
    public void addConnection(Connection connection) {
        if (connection == null) throw new IllegalArgumentException("Connection cannot be null");
        connections.add(connection);
    }
    public void addVariable(Variable variable) {
        if (variable == null) throw new IllegalArgumentException("Variable cannot be null");
        if (variables.stream().anyMatch(item -> item.id().equals(variable.id()))) {
            throw new IllegalArgumentException("Duplicate variable id '" + variable.id() + "'");
        }
        variables.add(variable);
    }
    public void addComment(Comment comment) {
        if (comment == null) throw new IllegalArgumentException("Comment cannot be null");
        if (comments.stream().anyMatch(item -> item.id().equals(comment.id()))) {
            throw new IllegalArgumentException("Duplicate comment id '" + comment.id() + "'");
        }
        comments.add(comment);
    }
    public void addFrame(Frame frame) {
        if (frame == null) throw new IllegalArgumentException("Frame cannot be null");
        if (frames.stream().anyMatch(item -> item.id().equals(frame.id()))) {
            throw new IllegalArgumentException("Duplicate frame id '" + frame.id() + "'");
        }
        frames.add(frame);
    }
    public Workflow copy() {
        Workflow copy = new Workflow(id, name);
        for (Node node : nodes) copy.nodes.add(node.copy());
        copy.connections.addAll(connections);
        copy.variables.addAll(variables);
        copy.comments.addAll(comments);
        copy.frames.addAll(frames);
        return copy;
    }
}
