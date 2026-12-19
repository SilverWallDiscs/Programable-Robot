package dev.silverwall.programmablerobot.flow.validation;

import dev.silverwall.programmablerobot.flow.compiler.FlowExpressionCompiler;
import dev.silverwall.programmablerobot.flow.model.Connection;
import dev.silverwall.programmablerobot.flow.model.FlowLimits;
import dev.silverwall.programmablerobot.flow.model.Node;
import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.model.PortDirection;
import dev.silverwall.programmablerobot.flow.model.Variable;
import dev.silverwall.programmablerobot.flow.model.Workflow;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeRegistry;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;
import dev.silverwall.programmablerobot.flow.serialization.FlowSerializer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Validates graph structure, registered node schemas, parameters and structured control regions. */
public final class FlowValidator {
    private static final Pattern VARIABLE_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{0,63}");
    private static final Set<String> PYTHON_KEYWORDS = Set.of(
            "False", "None", "True", "and", "as", "assert", "async", "await", "break", "class",
            "continue", "def", "del", "elif", "else", "except", "finally", "for", "from", "global",
            "if", "import", "in", "is", "lambda", "nonlocal", "not", "or", "pass", "raise", "return",
            "try", "while", "with", "yield"
    );

    private final FlowNodeRegistry registry;
    private final FlowLimits limits;

    public FlowValidator() {
        this(FlowNodeRegistry.builtIns(), FlowLimits.DEFAULT);
    }

    public FlowValidator(FlowNodeRegistry registry) {
        this(registry, FlowLimits.DEFAULT);
    }

    public FlowValidator(FlowNodeRegistry registry, FlowLimits limits) {
        this.registry = registry == null ? FlowNodeRegistry.builtIns() : registry;
        this.limits = limits == null ? FlowLimits.DEFAULT : limits;
    }

    public FlowValidationResult validate(Workflow workflow) {
        List<FlowDiagnostic> diagnostics = new ArrayList<>();
        if (workflow == null) {
            diagnostics.add(FlowDiagnostic.error("WORKFLOW_NULL", "Workflow is missing.", null, null));
            return new FlowValidationResult(diagnostics);
        }

        List<Node> nodes = workflow.nodes();
        if (nodes.isEmpty()) {
            diagnostics.add(FlowDiagnostic.error("WORKFLOW_EMPTY", "Add a Start node before compiling this workflow.", null, null));
            return new FlowValidationResult(diagnostics);
        }
        if (nodes.size() > limits.maxNodes()) {
            diagnostics.add(FlowDiagnostic.error("NODE_LIMIT",
                    "Workflow has " + nodes.size() + " nodes; the limit is " + limits.maxNodes() + ".", null, null));
        }

        try {
            FlowSerializer.serialize(workflow, limits);
        } catch (RuntimeException exception) {
            diagnostics.add(FlowDiagnostic.error("SERIALIZATION_INVALID", safeMessage(exception), null, null));
        }

        Map<String, Node> byId = new LinkedHashMap<>();
        Map<String, FlowNodeType> definitions = new HashMap<>();
        Map<String, List<Connection>> outgoing = new HashMap<>();
        Map<String, Integer> incomingCounts = new HashMap<>();
        Map<String, Integer> outputCounts = new HashMap<>();
        Set<Connection> uniqueConnections = new HashSet<>();
        List<Node> starts = new ArrayList<>();

        validateVariables(workflow, diagnostics);

        for (Node node : nodes) {
            byId.put(node.id(), node);
            if ("START".equals(node.typeId())) starts.add(node);

            FlowNodeType definition = registry.find(node.typeId()).orElse(null);
            if (definition == null) {
                diagnostics.add(FlowDiagnostic.error("UNKNOWN_NODE_TYPE",
                        "Node type '" + node.typeId() + "' is not registered.", node.id(), null));
                continue;
            }
            definitions.put(node.id(), definition);
            validateNodeSchema(node, definition, diagnostics);
        }

        for (Connection edge : workflow.connections()) {
            if (!uniqueConnections.add(edge)) {
                diagnostics.add(FlowDiagnostic.error("DUPLICATE_CONNECTION",
                        "This connection is duplicated.", edge.fromNodeId(), edge.outputPortId()));
                continue;
            }

            Node source = byId.get(edge.fromNodeId());
            Node target = byId.get(edge.toNodeId());
            if (source == null || target == null) {
                diagnostics.add(FlowDiagnostic.error("MISSING_ENDPOINT",
                        "Connection references a node that does not exist.",
                        source == null ? edge.fromNodeId() : edge.toNodeId(), null));
                continue;
            }

            Port output = source.findPort(edge.outputPortId());
            Port input = target.findPort(edge.inputPortId());
            if (output == null || input == null) {
                diagnostics.add(FlowDiagnostic.error("MISSING_PORT",
                        "Connection references a port that does not exist.", source.id(),
                        output == null ? edge.outputPortId() : edge.inputPortId()));
                continue;
            }
            if (output.direction() != PortDirection.OUTPUT || input.direction() != PortDirection.INPUT) {
                diagnostics.add(FlowDiagnostic.error("PORT_DIRECTION",
                        "Connections must go from an output port to an input port.", source.id(), output.id()));
                continue;
            }
            if (!Port.canConnect(output, input)) {
                diagnostics.add(FlowDiagnostic.error("PORT_TYPE_MISMATCH",
                        "The connected ports have incompatible data types.", source.id(), output.id()));
                continue;
            }

            incomingCounts.merge(portKey(target.id(), input.id()), 1, Integer::sum);
            outputCounts.merge(portKey(source.id(), output.id()), 1, Integer::sum);
            if (output.isFlow()) outgoing.computeIfAbsent(source.id(), ignored -> new ArrayList<>()).add(edge);
        }

        for (Node node : nodes) {
            for (Port port : node.ports()) {
                int count = incomingCounts.getOrDefault(portKey(node.id(), port.id()), 0);
                if (port.direction() == PortDirection.INPUT && port.required() && count == 0) {
                    diagnostics.add(FlowDiagnostic.error("REQUIRED_INPUT",
                            "Required input '" + port.name() + "' is not connected.", node.id(), port.id()));
                }
                if (port.direction() == PortDirection.INPUT && count > 1) {
                    diagnostics.add(FlowDiagnostic.error("MULTIPLE_INPUT_CONNECTIONS",
                            "Input '" + port.name() + "' can only have one connection.", node.id(), port.id()));
                }
                if (port.direction() == PortDirection.OUTPUT && port.isFlow()
                        && outputCounts.getOrDefault(portKey(node.id(), port.id()), 0) > 1) {
                    diagnostics.add(FlowDiagnostic.error("FLOW_FAN_OUT",
                            "A flow output can only connect to one next node.", node.id(), port.id()));
                }
            }
        }

        if (starts.size() != 1) {
            diagnostics.add(FlowDiagnostic.error("START_COUNT",
                    starts.isEmpty() ? "Workflow needs exactly one Start node." :
                            "Workflow has " + starts.size() + " Start nodes; use exactly one per workflow.",
                    starts.isEmpty() ? null : starts.get(0).id(), null));
        } else {
            Node start = starts.get(0);
            if (incomingCounts.entrySet().stream().anyMatch(entry ->
                    entry.getKey().startsWith(start.id() + "\u0000") && entry.getValue() > 0)) {
                diagnostics.add(FlowDiagnostic.error("START_HAS_INPUT",
                        "The Start node cannot receive a flow connection.", start.id(), null));
            }
        }

        validateStructuredNodes(nodes, byId, outgoing, workflow.variables(), diagnostics);
        validateApiResultVariables(nodes, definitions, workflow.variables(), diagnostics);
        validateCycles(nodes, byId, outgoing, diagnostics);

        if (starts.size() == 1) {
            Set<String> reachable = reachableFrom(starts.get(0).id(), outgoing, byId);
            for (Node node : nodes) {
                if (!reachable.contains(node.id())) {
                    diagnostics.add(FlowDiagnostic.warning("ORPHAN_NODE",
                            "Node is not reachable from Start.", node.id(), null));
                }
            }
        }

        return new FlowValidationResult(diagnostics);
    }

    private void validateApiResultVariables(List<Node> nodes, Map<String, FlowNodeType> definitions,
                                            List<Variable> variables, List<FlowDiagnostic> diagnostics) {
        for (Node node : nodes) {
            FlowNodeType definition = definitions.get(node.id());
            if (definition == null || !definition.compilerKey().startsWith("api.")) continue;
            String[] parts = definition.compilerKey().split("\\.", 3);
            if (parts.length != 3 || "void".equals(parts[1])) continue;

            String resultName = node.parameter("result", "").strip();
            if (resultName.isEmpty()) continue;

            Variable target = variables.stream().filter(variable -> variable.name().equals(resultName))
                    .findFirst().orElse(null);
            if (target == null) {
                diagnostics.add(FlowDiagnostic.error("API_RESULT_VARIABLE_MISSING",
                        "Result variable '" + resultName + "' is not declared in this workflow.", node.id(), "result"));
                continue;
            }

            dev.silverwall.programmablerobot.flow.model.FlowDataType expected = switch (parts[1]) {
                case "boolean" -> dev.silverwall.programmablerobot.flow.model.FlowDataType.BOOL;
                case "integer" -> dev.silverwall.programmablerobot.flow.model.FlowDataType.NUMBER;
                case "string" -> dev.silverwall.programmablerobot.flow.model.FlowDataType.STRING;
                case "list" -> dev.silverwall.programmablerobot.flow.model.FlowDataType.LIST;
                case "dict" -> dev.silverwall.programmablerobot.flow.model.FlowDataType.DICT;
                default -> null;
            };
            if (expected == null) {
                diagnostics.add(FlowDiagnostic.error("API_RESULT_TYPE_UNKNOWN",
                        "Unknown RobotApi result type '" + parts[1] + "'.", node.id(), "result"));
            } else if (target.dataType() != expected
                    && target.dataType() != dev.silverwall.programmablerobot.flow.model.FlowDataType.ANY) {
                diagnostics.add(FlowDiagnostic.error("API_RESULT_TYPE_MISMATCH",
                        "RobotApi result requires " + expected + " but variable '" + resultName
                                + "' has type " + target.dataType() + ".", node.id(), "result"));
            }
        }
    }

    private void validateNodeSchema(Node node, FlowNodeType definition, List<FlowDiagnostic> diagnostics) {
        for (Port declared : definition.ports()) {
            Port actual = node.findPort(declared.id());
            if (actual == null) {
                diagnostics.add(FlowDiagnostic.error("NODE_PORT_MISSING",
                        "Node is missing its registered '" + declared.id() + "' port.", node.id(), declared.id()));
            } else if (actual.direction() != declared.direction() || actual.dataType() != declared.dataType()
                    || actual.isFlow() != declared.isFlow() || actual.required() != declared.required()) {
                diagnostics.add(FlowDiagnostic.error("NODE_PORT_SCHEMA",
                        "Port '" + declared.id() + "' does not match the registered node schema.", node.id(), declared.id()));
            }
        }
        for (Port actual : node.ports()) {
            if (definition.findPort(actual.id()) == null) {
                diagnostics.add(FlowDiagnostic.error("NODE_PORT_UNKNOWN",
                        "Port '" + actual.id() + "' is not declared by this node type.", node.id(), actual.id()));
            }
        }
        for (FlowParameterDefinition parameter : definition.parameters()) {
            String value = node.parameter(parameter.id(), parameter.defaultValue());
            parameter.validationError(value).ifPresent(message ->
                    diagnostics.add(FlowDiagnostic.error("PARAMETER_INVALID",
                            parameter.label() + ": " + message + ".", node.id(), parameter.id())));
        }
        for (Map.Entry<String, String> entry : node.parameters().entrySet()) {
            if (definition.findParameter(entry.getKey()) == null && entry.getValue() != null
                    && !entry.getValue().isBlank()) {
                diagnostics.add(FlowDiagnostic.warning("PARAMETER_UNUSED",
                        "Parameter '" + entry.getKey() + "' is not used by this node version.", node.id(), entry.getKey()));
            }
        }
    }

    private void validateVariables(Workflow workflow, List<FlowDiagnostic> diagnostics) {
        Set<String> names = new HashSet<>();
        for (Variable variable : workflow.variables()) {
            if (!VARIABLE_NAME.matcher(variable.name()).matches() || PYTHON_KEYWORDS.contains(variable.name())
                    || variable.name().equalsIgnoreCase("true") || variable.name().equalsIgnoreCase("false")) {
                diagnostics.add(FlowDiagnostic.error("VARIABLE_NAME",
                        "Variable name '" + variable.name() + "' must be a valid, non-keyword identifier.", null, variable.id()));
            }
            if (!names.add(variable.name())) {
                diagnostics.add(FlowDiagnostic.error("VARIABLE_DUPLICATE_NAME",
                        "Variable name '" + variable.name() + "' is duplicated.", null, variable.id()));
            }
            try {
                FlowExpressionCompiler.pythonLiteral(variable.dataType(), variable.initialValue());
            } catch (IllegalArgumentException exception) {
                diagnostics.add(FlowDiagnostic.error("VARIABLE_INITIAL_VALUE",
                        "Variable '" + variable.name() + "': " + safeMessage(exception), null, variable.id()));
            }
        }
    }

    private void validateStructuredNodes(List<Node> nodes, Map<String, Node> byId,
                                         Map<String, List<Connection>> outgoing, List<Variable> variables,
                                         List<FlowDiagnostic> diagnostics) {
        Set<String> matchedLoopEnds = new HashSet<>();
        for (Node node : nodes) {
            switch (node.typeId()) {
                case "SET" -> {
                    String variableName = node.parameter("name", "counter");
                    Variable target = variables.stream().filter(variable -> variable.name().equals(variableName))
                            .findFirst().orElse(null);
                    if (target == null) {
                        diagnostics.add(FlowDiagnostic.error("VARIABLE_NOT_FOUND",
                                "Variable '" + variableName + "' is not declared in this workflow.", node.id(), "name"));
                    } else {
                        try {
                            FlowExpressionCompiler.compileAssignment(node.parameter("value", "0"), variables, target.dataType());
                        } catch (IllegalArgumentException exception) {
                            diagnostics.add(FlowDiagnostic.error("EXPRESSION_INVALID",
                                    "Variable assignment: " + safeMessage(exception), node.id(), "value"));
                        }
                    }
                }
                case "IF" -> {
                    String yes = target(outgoing, node.id(), "true");
                    String no = target(outgoing, node.id(), "false");
                    List<String> heads = new ArrayList<>();
                    if (yes != null) heads.add(yes);
                    if (no != null) heads.add(no);
                    if (yes == null) {
                        diagnostics.add(FlowDiagnostic.error("IF_TRUE_MISSING",
                                "If needs a connected True path.", node.id(), "true"));
                    } else {
                        String merge = findNearestJoin(heads, "IF_MERGE", outgoing, byId);
                        if (merge == null) {
                            diagnostics.add(FlowDiagnostic.error("IF_MERGE_MISSING",
                                    "True and False paths must meet at an If Merge node.", node.id(), null));
                        } else {
                            validateBranchMerge(yes, node.id(), "true", merge, "true", outgoing, byId, diagnostics);
                            if (no != null) validateBranchMerge(no, node.id(), "false", merge, "false", outgoing, byId, diagnostics);
                        }
                    }
                    try {
                        FlowExpressionCompiler.compile(node.parameter("condition", "True"), variables);
                    } catch (IllegalArgumentException exception) {
                        diagnostics.add(FlowDiagnostic.error("EXPRESSION_INVALID",
                                "If condition: " + safeMessage(exception), node.id(), "condition"));
                    }
                }
                case "FOR", "WHILE" -> {
                    String body = target(outgoing, node.id(), "body");
                    String done = target(outgoing, node.id(), "done");
                    if (body == null) diagnostics.add(FlowDiagnostic.error("LOOP_BODY_MISSING",
                            "Loop needs a connected Body path.", node.id(), "body"));
                    if (done == null) diagnostics.add(FlowDiagnostic.error("LOOP_DONE_MISSING",
                            "Loop needs a connected Done path.", node.id(), "done"));
                    if (body != null) {
                        List<String> ends = findMatchingLoopEnds(body, node.id(), outgoing, byId);
                        if (ends.size() != 1) {
                            diagnostics.add(FlowDiagnostic.error("LOOP_END_INVALID",
                                    "Loop body must end at exactly one Loop End connected back to this loop.",
                                    node.id(), "continue"));
                        } else if (!matchedLoopEnds.add(ends.get(0))) {
                            diagnostics.add(FlowDiagnostic.error("LOOP_END_SHARED",
                                    "A Loop End can only belong to one loop.", ends.get(0), "continue"));
                        }
                    }
                    if ("WHILE".equals(node.typeId())) {
                        try {
                            FlowExpressionCompiler.compile(node.parameter("condition", "False"), variables);
                        } catch (IllegalArgumentException exception) {
                            diagnostics.add(FlowDiagnostic.error("EXPRESSION_INVALID",
                                    "While condition: " + safeMessage(exception), node.id(), "condition"));
                        }
                    }
                }
                case "TRY" -> {
                    String tryHead = target(outgoing, node.id(), "try");
                    String exceptHead = target(outgoing, node.id(), "except");
                    String finallyHead = target(outgoing, node.id(), "finally");
                    List<String> heads = new ArrayList<>();
                    if (tryHead != null) heads.add(tryHead);
                    if (exceptHead != null) heads.add(exceptHead);
                    if (finallyHead != null) heads.add(finallyHead);
                    if (tryHead == null) {
                        diagnostics.add(FlowDiagnostic.error("TRY_BODY_MISSING",
                                "Try needs a connected Try path.", node.id(), "try"));
                    }
                    if (exceptHead == null && finallyHead == null) {
                        diagnostics.add(FlowDiagnostic.error("TRY_HANDLER_MISSING",
                                "Try needs at least one Catch or Finally path.", node.id(), null));
                    }
                    if (!heads.isEmpty()) {
                        String merge = findNearestJoin(heads, "TRY_MERGE", outgoing, byId);
                        if (merge == null) {
                            diagnostics.add(FlowDiagnostic.error("TRY_MERGE_MISSING",
                                    "Every connected Try, Catch and Finally path must meet at Try Merge.", node.id(), null));
                        } else {
                            if (tryHead != null) validateBranchMerge(tryHead, node.id(), "try", merge, "try", outgoing, byId, diagnostics);
                            if (exceptHead != null) validateBranchMerge(exceptHead, node.id(), "except", merge, "except", outgoing, byId, diagnostics);
                            if (finallyHead != null) validateBranchMerge(finallyHead, node.id(), "finally", merge, "finally", outgoing, byId, diagnostics);
                        }
                    }
                }
                case "IF_MERGE" -> {
                    if (incomingTo(node.id(), "true", outgoing) == 0) {
                        diagnostics.add(FlowDiagnostic.error("IF_MERGE_TRUE_MISSING",
                                "If Merge needs its True input connected.", node.id(), "true"));
                    }
                }
                case "TRY_MERGE" -> {
                    if (incomingTo(node.id(), "try", outgoing) == 0) {
                        diagnostics.add(FlowDiagnostic.error("TRY_MERGE_TRY_MISSING",
                                "Try Merge needs its Try input connected.", node.id(), "try"));
                    }
                }
                case "LOOP_END" -> {
                    String loopId = target(outgoing, node.id(), "continue");
                    Node loop = loopId == null ? null : byId.get(loopId);
                    if (loop == null || !(loop.typeId().equals("FOR") || loop.typeId().equals("WHILE"))
                            || !"continue".equals(inputPortFor(outgoing, node.id(), "continue"))) {
                        diagnostics.add(FlowDiagnostic.error("LOOP_BACK_EDGE_INVALID",
                                "Loop End must connect to the Continue input of a Repeat or While node.",
                                node.id(), "continue"));
                    }
                }
                default -> { }
            }
        }
        for (Node node : nodes) {
            if ("LOOP_END".equals(node.typeId()) && !matchedLoopEnds.contains(node.id())) {
                diagnostics.add(FlowDiagnostic.error("LOOP_END_ORPHAN",
                        "Loop End must be inside exactly one Repeat or While body.", node.id(), null));
            }
        }
    }

    private void validateBranchMerge(String head, String parentId, String parentOutput,
                                     String mergeId, String expectedInput,
                                     Map<String, List<Connection>> outgoing, Map<String, Node> byId,
                                     List<FlowDiagnostic> diagnostics) {
        Set<String> reachable = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        if (head.equals(mergeId)) {
            reachable.add(parentId);
        } else {
            queue.add(head);
        }
        while (!queue.isEmpty()) {
            String current = queue.removeFirst();
            if (current.equals(mergeId) || !reachable.add(current)) continue;
            for (Connection edge : outgoing.getOrDefault(current, List.of())) {
                if (isLoopBackEdge(edge, byId)) continue;
                if (!edge.toNodeId().equals(mergeId)) queue.addLast(edge.toNodeId());
            }
        }

        boolean foundExpected = false;
        for (String sourceId : reachable) {
            for (Connection edge : outgoing.getOrDefault(sourceId, List.of())) {
                if (!edge.toNodeId().equals(mergeId)) continue;
                if (head.equals(mergeId) && sourceId.equals(parentId)
                        && !edge.outputPortId().equals(parentOutput)) continue;
                if (edge.inputPortId().equals(expectedInput)) {
                    foundExpected = true;
                } else {
                    diagnostics.add(FlowDiagnostic.error("MERGE_INPUT_MISMATCH",
                            "This branch must connect to the '" + expectedInput + "' input of its merge node.",
                            sourceId, edge.outputPortId()));
                }
            }
        }
        if (!foundExpected) {
            diagnostics.add(FlowDiagnostic.error("MERGE_INPUT_MISSING",
                    "This branch does not reach the expected '" + expectedInput + "' merge input.",
                    parentId, parentOutput));
        }
    }

    private int incomingTo(String nodeId, String portId, Map<String, List<Connection>> outgoing) {
        int count = 0;
        for (List<Connection> edges : outgoing.values()) {
            for (Connection edge : edges) {
                if (edge.toNodeId().equals(nodeId) && edge.inputPortId().equals(portId)) count++;
            }
        }
        return count;
    }

    private String inputPortFor(Map<String, List<Connection>> outgoing, String sourceId, String outputId) {
        for (Connection edge : outgoing.getOrDefault(sourceId, List.of())) {
            if (edge.outputPortId().equals(outputId)) return edge.inputPortId();
        }
        return null;
    }

    private String target(Map<String, List<Connection>> outgoing, String sourceId, String outputId) {
        for (Connection edge : outgoing.getOrDefault(sourceId, List.of())) {
            if (edge.outputPortId().equals(outputId)) return edge.toNodeId();
        }
        return null;
    }

    private String findNearestJoin(List<String> heads, String typeId,
                                   Map<String, List<Connection>> outgoing, Map<String, Node> byId) {
        if (heads.isEmpty()) return null;
        List<Map<String, Integer>> distances = heads.stream()
                .map(head -> distancesFrom(head, outgoing, byId)).toList();
        Set<String> candidates = new LinkedHashSet<>(distances.get(0).keySet());
        for (int index = 1; index < distances.size(); index++) candidates.retainAll(distances.get(index).keySet());
        return candidates.stream().filter(id -> byId.containsKey(id) && byId.get(id).typeId().equals(typeId))
                .min(Comparator.comparingInt((String id) ->
                        distances.stream().mapToInt(map -> map.getOrDefault(id, 1_000_000)).sum())
                        .thenComparing(id -> id))
                .orElse(null);
    }

    private Map<String, Integer> distancesFrom(String first, Map<String, List<Connection>> outgoing,
                                               Map<String, Node> byId) {
        Map<String, Integer> distances = new HashMap<>();
        Deque<String> queue = new ArrayDeque<>();
        distances.put(first, 0);
        queue.add(first);
        while (!queue.isEmpty()) {
            String current = queue.removeFirst();
            int nextDistance = distances.get(current) + 1;
            for (Connection edge : outgoing.getOrDefault(current, List.of())) {
                if (isLoopBackEdge(edge, byId)) continue;
                if (distances.putIfAbsent(edge.toNodeId(), nextDistance) == null) queue.addLast(edge.toNodeId());
            }
        }
        return distances;
    }

    private List<String> findMatchingLoopEnds(String bodyHead, String loopId,
                                              Map<String, List<Connection>> outgoing, Map<String, Node> byId) {
        List<String> matches = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        queue.add(bodyHead);
        while (!queue.isEmpty()) {
            String current = queue.removeFirst();
            if (!seen.add(current)) continue;
            Node node = byId.get(current);
            if (node == null) continue;
            if ("LOOP_END".equals(node.typeId())) {
                if (loopId.equals(target(outgoing, current, "continue"))) matches.add(current);
                continue;
            }
            if (("FOR".equals(node.typeId()) || "WHILE".equals(node.typeId())) && !loopId.equals(current)) {
                String afterNested = target(outgoing, current, "done");
                if (afterNested != null) queue.addLast(afterNested);
                continue;
            }
            for (Connection edge : outgoing.getOrDefault(current, List.of())) {
                if (!isLoopBackEdge(edge, byId)) queue.addLast(edge.toNodeId());
            }
        }
        return matches;
    }

    private void validateCycles(List<Node> nodes, Map<String, Node> byId,
                                Map<String, List<Connection>> outgoing,
                                List<FlowDiagnostic> diagnostics) {
        Map<String, Integer> colors = new HashMap<>();
        for (Node node : nodes) {
            if (colors.getOrDefault(node.id(), 0) == 0) {
                visitCycle(node.id(), byId, outgoing, colors, diagnostics);
            }
        }
    }

    private void visitCycle(String nodeId, Map<String, Node> byId, Map<String, List<Connection>> outgoing,
                            Map<String, Integer> colors, List<FlowDiagnostic> diagnostics) {
        colors.put(nodeId, 1);
        for (Connection edge : outgoing.getOrDefault(nodeId, List.of())) {
            if (isLoopBackEdge(edge, byId)) continue;
            int color = colors.getOrDefault(edge.toNodeId(), 0);
            if (color == 1) {
                diagnostics.add(FlowDiagnostic.error("FLOW_CYCLE",
                        "Unexpected flow cycle. Use a Repeat or While node with a Loop End marker for loops.",
                        nodeId, edge.outputPortId()));
            } else if (color == 0) {
                visitCycle(edge.toNodeId(), byId, outgoing, colors, diagnostics);
            }
        }
        colors.put(nodeId, 2);
    }

    private Set<String> reachableFrom(String start, Map<String, List<Connection>> outgoing,
                                      Map<String, Node> byId) {
        Set<String> reachable = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        queue.add(start);
        while (!queue.isEmpty()) {
            String current = queue.removeFirst();
            if (!reachable.add(current)) continue;
            for (Connection edge : outgoing.getOrDefault(current, List.of())) {
                if (!isLoopBackEdge(edge, byId)) queue.addLast(edge.toNodeId());
            }
        }
        return reachable;
    }

    private boolean isLoopBackEdge(Connection edge, Map<String, Node> byId) {
        Node source = byId.get(edge.fromNodeId());
        Node target = byId.get(edge.toNodeId());
        return source != null && target != null && "LOOP_END".equals(source.typeId())
                && "continue".equals(edge.outputPortId())
                && ("FOR".equals(target.typeId()) || "WHILE".equals(target.typeId()))
                && "continue".equals(edge.inputPortId());
    }

    private static String portKey(String nodeId, String portId) {
        return nodeId + "\u0000" + portId;
    }

    private static String safeMessage(Throwable throwable) {
        String message = throwable.getMessage();
        return message == null || message.isBlank() ? throwable.getClass().getSimpleName() : message;
    }
}
