package dev.silverwall.programmablerobot.flow.registry;

import dev.silverwall.programmablerobot.flow.registry.builtin.BuiltInFlowNodes;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Extensible registry of visual node schemas. Registration is explicit and
 * duplicate IDs fail fast instead of silently replacing existing behavior.
 */
public final class FlowNodeRegistry {
    private static final FlowNodeRegistry BUILT_INS = createBuiltIns();

    private final Map<String, FlowNodeType> types = new LinkedHashMap<>();

    /** Creates a registry containing the built-in legacy nodes. */
    public FlowNodeRegistry() {
        this(true);
    }

    private FlowNodeRegistry(boolean registerBuiltIns) {
        if (registerBuiltIns) BuiltInFlowNodes.registerAll(this);
    }

    private static FlowNodeRegistry createBuiltIns() {
        return new FlowNodeRegistry(true);
    }

    public static FlowNodeRegistry builtIns() {
        return BUILT_INS;
    }

    /** Empty registry for isolated extensions and tests. */
    public static FlowNodeRegistry empty() {
        return new FlowNodeRegistry(false);
    }

    public synchronized void register(FlowNodeDefinition definition) {
        if (definition == null) throw new IllegalArgumentException("Node definition cannot be null");
        register(definition.createType());
    }

    public synchronized void register(FlowNodeType type) {
        if (type == null) throw new IllegalArgumentException("Node type cannot be null");
        if (types.containsKey(type.id())) {
            throw new IllegalArgumentException("A Flow node with ID '" + type.id() + "' is already registered");
        }
        types.put(type.id(), type);
    }

    public synchronized Optional<FlowNodeType> find(String id) {
        return Optional.ofNullable(types.get(id));
    }

    public synchronized FlowNodeType require(String id) {
        return find(id).orElseThrow(() -> new IllegalArgumentException("Unknown Flow node: " + id));
    }

    public synchronized List<FlowNodeType> all() {
        return List.copyOf(types.values());
    }

    public synchronized Collection<String> ids() {
        return List.copyOf(types.keySet());
    }

    public synchronized int size() {
        return types.size();
    }
}
