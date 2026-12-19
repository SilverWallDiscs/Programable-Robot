package dev.silverwall.programmablerobot.flow.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Node {
    private final String id;
    private final String typeId;
    private int x;
    private int y;
    private final List<Port> ports = new ArrayList<>();
    private final Map<String, String> parameters = new LinkedHashMap<>();

    public Node(String id, String typeId, int x, int y, Collection<Port> ports, Map<String, String> parameters) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Node id cannot be blank");
        if (typeId == null || typeId.isBlank()) throw new IllegalArgumentException("Node type cannot be blank");
        this.id = id;
        this.typeId = typeId;
        this.x = x;
        this.y = y;
        replacePorts(ports == null ? List.of() : ports);
        if (parameters != null) parameters.forEach(this::setParameter);
    }

    public Node(String id, String typeId, int x, int y) {
        this(id, typeId, x, y, List.of(), Map.of());
    }

    public String id() { return id; }
    public String typeId() { return typeId; }
    public int x() { return x; }
    public int y() { return y; }
    public List<Port> ports() { return List.copyOf(ports); }
    public Map<String, String> parameters() { return Collections.unmodifiableMap(parameters); }
    public void setPosition(int x, int y) { this.x = x; this.y = y; }
    public String parameter(String key, String fallback) { return parameters.getOrDefault(key, fallback); }

    public void setParameter(String key, String value) {
        if (key == null || key.isBlank()) throw new IllegalArgumentException("Parameter key cannot be blank");
        parameters.put(key, value == null ? "" : value);
    }

    public void removeParameter(String key) { parameters.remove(key); }

    public void addPort(Port port) {
        if (port == null) throw new IllegalArgumentException("Port cannot be null");
        if (ports.stream().anyMatch(existing -> existing.id().equals(port.id()))) {
            throw new IllegalArgumentException("Duplicate port id '" + port.id() + "' on node '" + id + "'");
        }
        ports.add(port);
    }

    public void replacePorts(Collection<Port> replacement) {
        ports.clear();
        if (replacement != null) for (Port port : replacement) addPort(port);
    }

    public Port findPort(String portId) {
        if (portId == null) return null;
        for (Port port : ports) if (port.id().equals(portId)) return port;
        return null;
    }

    public Node copy() { return new Node(id, typeId, x, y, ports, parameters); }
}
