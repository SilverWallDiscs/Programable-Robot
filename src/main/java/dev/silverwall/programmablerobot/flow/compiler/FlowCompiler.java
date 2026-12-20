package dev.silverwall.programmablerobot.flow.compiler;

import dev.silverwall.programmablerobot.flow.model.Connection;
import dev.silverwall.programmablerobot.flow.model.Node;
import dev.silverwall.programmablerobot.flow.model.Variable;
import dev.silverwall.programmablerobot.flow.model.Workflow;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeRegistry;
import dev.silverwall.programmablerobot.flow.validation.FlowDiagnostic;
import dev.silverwall.programmablerobot.flow.validation.FlowValidationResult;
import dev.silverwall.programmablerobot.flow.validation.FlowValidator;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;

/** Compiles a validated RobOS Flow graph into structured, throttled Python. */
public final class FlowCompiler {
    private final FlowNodeRegistry registry;
    private final FlowValidator validator;
    private final FlowCompilerOptions options;

    public FlowCompiler() {
        this(FlowNodeRegistry.builtIns(), FlowCompilerOptions.DEFAULT, dev.silverwall.programmablerobot.flow.model.FlowLimits.DEFAULT);
    }

    public FlowCompiler(FlowNodeRegistry registry) {
        this(registry, FlowCompilerOptions.DEFAULT, dev.silverwall.programmablerobot.flow.model.FlowLimits.DEFAULT);
    }

    public FlowCompiler(FlowNodeRegistry registry, FlowCompilerOptions options) {
        this(registry, options, dev.silverwall.programmablerobot.flow.model.FlowLimits.DEFAULT);
    }

    public FlowCompiler(FlowNodeRegistry registry, FlowCompilerOptions options,
                        dev.silverwall.programmablerobot.flow.model.FlowLimits limits) {
        this.registry = registry == null ? FlowNodeRegistry.builtIns() : registry;
        this.validator = new FlowValidator(this.registry, limits);
        this.options = options == null ? FlowCompilerOptions.DEFAULT : options;
    }

    public FlowCompilationResult compile(Workflow workflow) {
        FlowValidationResult validation = validator.validate(workflow);
        if (validation.hasErrors()) throw new FlowCompilationException(validation.diagnostics());

        return new Session(workflow, validation.diagnostics()).compile();
    }

    private final class Session {
        private final Workflow workflow;
        private final List<FlowDiagnostic> diagnostics;
        private final Map<String, Node> nodes = new LinkedHashMap<>();
        private final Map<String, List<Connection>> outgoing = new HashMap<>();
        private final Set<String> compiledNodes = new HashSet<>();
        private final StringBuilder source = new StringBuilder();
        private final NavigableMap<Integer, String> sourceMap = new TreeMap<>();
        private int line = 1;

        private Session(Workflow workflow, List<FlowDiagnostic> diagnostics) {
            this.workflow = workflow;
            this.diagnostics = diagnostics;
            for (Node node : workflow.nodes()) nodes.put(node.id(), node);
            for (Connection edge : workflow.connections()) {
                Node from = nodes.get(edge.fromNodeId());
                if (from != null && from.findPort(edge.outputPortId()) != null
                        && from.findPort(edge.outputPortId()).isFlow()) {
                    outgoing.computeIfAbsent(from.id(), ignored -> new ArrayList<>()).add(edge);
                }
            }
        }

        private FlowCompilationResult compile() {
            Node start = nodes.values().stream().filter(node -> "START".equals(node.typeId())).findFirst()
                    .orElseThrow(() -> failure("START_COUNT", "Workflow needs exactly one Start node.", null, null));
            compiledNodes.add(start.id());
            emit(start.id(), 0, "# RobOS Flow generated program");
            emit(start.id(), 0, "_flow_vars = {}");
            for (Variable variable : workflow.variables()) {
                String literal;
                try {
                    literal = FlowExpressionCompiler.pythonLiteral(variable.dataType(), variable.initialValue());
                } catch (IllegalArgumentException exception) {
                    throw failure("VARIABLE_INITIAL_VALUE", "Variable '" + variable.name() + "': "
                            + exception.getMessage(), null, variable.id());
                }
                emit(start.id(), 0, "_flow_vars[" + FlowExpressionCompiler.pythonString(variable.id()) + "] = " + literal);
            }
            String first = target(start.id(), "next");
            compileSequence(first, null, 0, 0);

            if (source.length() > options.maxGeneratedCharacters()) {
                throw failure("GENERATED_SOURCE_LIMIT",
                        "Generated Python exceeds the " + options.maxGeneratedCharacters() + " character limit.", start.id(), null);
            }
            return new FlowCompilationResult(source.toString(), sourceMap, diagnostics);
        }

        private void compileSequence(String first, String stopAt, int indent, int depth) {
            if (depth > options.maxNestingDepth()) {
                throw failure("NESTING_LIMIT", "Workflow nesting exceeds " + options.maxNestingDepth() + " levels.", stopAt, null);
            }
            Set<String> path = new HashSet<>();
            String current = first;
            while (current != null && !current.equals(stopAt)) {
                if (!path.add(current)) {
                    throw failure("FLOW_CYCLE", "Unexpected cycle reached during compilation.", current, null);
                }
                Node node = nodes.get(current);
                if (node == null) throw failure("MISSING_NODE", "A connected node no longer exists.", current, null);
                if (!compiledNodes.add(current)) {
                    throw failure("NODE_REUSED", "A node is reached more than once. Duplicate or shared branch paths are not supported.",
                            current, null);
                }

                String compilerKey = registry.require(node.typeId()).compilerKey();
                switch (compilerKey) {
                    case "legacy.start" -> throw failure("START_NESTED", "Start can only appear at the beginning.", node.id(), null);
                    case "legacy.move" -> emit(node.id(), indent, "move(" + FlowExpressionCompiler.pythonString(parameter(node, "value", "forward")) + ")");
                    case "legacy.wait" -> emit(node.id(), indent, "sleep(" + number(node, "value", "1.0") + ")");
                    case "legacy.break_block" -> emit(node.id(), indent, "break_block()");
                    case "legacy.look" -> emit(node.id(), indent, "look(" + FlowExpressionCompiler.pythonString(parameter(node, "value", "north")) + ")");
                    case "legacy.use" -> emit(node.id(), indent, "use()");
                    case "legacy.say" -> emit(node.id(), indent, "say(" + FlowExpressionCompiler.pythonString(parameter(node, "value", "")) + ")");
                    case "data.set_variable" -> {
                        String variableName = parameter(node, "name", "counter");
                        Variable variable = workflow.variables().stream()
                                .filter(item -> item.name().equals(variableName)).findFirst()
                                .orElseThrow(() -> failure("VARIABLE_NOT_FOUND",
                                        "Variable '" + variableName + "' is not declared.", node.id(), "name"));
                        String value;
                        try {
                            value = FlowExpressionCompiler.compileAssignment(parameter(node, "value", "0"),
                                    workflow.variables(), variable.dataType());
                        } catch (IllegalArgumentException exception) {
                            throw failure("EXPRESSION_INVALID", "Variable assignment: " + exception.getMessage(),
                                    node.id(), "value");
                        }
                        emit(node.id(), indent, "_flow_vars[" + FlowExpressionCompiler.pythonString(variable.id()) + "] = " + value);
                    }
                    case "control.if" -> current = compileIf(node, indent, depth);
                    case "control.for" -> current = compileFor(node, indent, depth);
                    case "control.while" -> current = compileWhile(node, indent, depth);
                    case "control.try" -> current = compileTry(node, indent, depth);
                    case "control.if_merge", "control.try_merge", "control.loop_end" ->
                            throw failure("STRUCTURAL_NODE_POSITION", "Structural node must be reached through its parent control node.",
                                    node.id(), null);
                    default -> {
                        if (compilerKey.startsWith("api.")) {
                            compileRobotApiNode(node, compilerKey, indent);
                        } else {
                            throw failure("COMPILER_NOT_REGISTERED",
                                    "No compiler handler is registered for '" + compilerKey + "'.", node.id(), null);
                        }
                    }
                }
                if (current == null || current.equals(stopAt)) return;
                if (isControlNode(node.typeId())) continue;
                current = target(node.id(), "next");
            }
        }

        private void compileRobotApiNode(Node node, String compilerKey, int indent) {
            String[] parts = compilerKey.split("\\.", 3);
            if (parts.length != 3 || !"api".equals(parts[0])) {
                throw failure("API_COMPILER_KEY_INVALID", "Invalid RobotApi compiler key.", node.id(), null);
            }
            String resultKind = parts[1];
            String operation = parts[2];
            String expression = switch (operation) {
                case "walk_force" -> "walk_force(" + string(node, "direction", "forward") + ")";
                case "up" -> "up()";
                case "down" -> "down()";
                case "jump" -> parameter(node, "direction", "").isBlank()
                        ? "jump()" : "jump(" + string(node, "direction", "") + ")";
                case "jetpack" -> "jetpack(" + bool(node, "enabled", true) + ")";
                case "move_to" -> "move_to(" + integer(node, "x", "0") + ", "
                        + integer(node, "y", "64") + ", " + integer(node, "z", "0") + ")";
                case "hit" -> "hit()";
                case "place_block" -> "place_block()";
                case "fix_position" -> "fix_position()";
                case "harvest" -> "harvest()";
                case "plant" -> "plant(" + string(node, "item", "minecraft:wheat_seeds") + ")";
                case "home" -> "home()";
                case "equip" -> "equip(" + string(node, "item", "minecraft:stone") + ")";
                case "drop" -> parameter(node, "item", "").isBlank() ? "drop()"
                        : "drop(" + string(node, "item", "") + ", " + integer(node, "amount", "64") + ")";
                case "use_item" -> "use(" + string(node, "item", "minecraft:bone_meal") + ")";
                case "transfer" -> "transfer(" + string(node, "item", "minecraft:cobblestone") + ", "
                        + string(node, "direction", "r") + ", " + integer(node, "amount", "64") + ")";
                case "wander" -> "wander(" + integer(node, "seconds", "0") + ")";
                case "stop_wander" -> "stop_wander()";
                case "sit" -> "sit()";
                case "dance" -> "dance()";
                case "looking" -> "looking(" + integer(node, "distance", "5") + ")";
                case "detect" -> "detect(" + string(node, "direction", "front") + ")";
                case "inspect" -> "inspect(" + string(node, "direction", "front") + ")";
                case "can_move" -> "can_move(" + string(node, "direction", "forward") + ")";
                case "scan_entities" -> "scan_entities(" + integer(node, "radius", "16") + ")";
                case "scan_blocks" -> "scan_blocks(" + string(node, "block", "minecraft:stone")
                        + ", " + integer(node, "radius", "16") + ")";
                case "battery" -> "battery()";
                case "is_charging" -> "ischarging()";
                case "coords" -> "coords()";
                case "inventory" -> "inv()";
                case "count_item" -> "inv(" + string(node, "item", "minecraft:cobblestone") + ")";
                case "has_item" -> "has(" + string(node, "item", "minecraft:cobblestone") + ")";
                case "has_items" -> "has_items()";
                case "surround" -> "surround()";
                case "rename" -> "name(" + string(node, "name", "Robot") + ")";
                case "log" -> "log(" + string(node, "message", "RobOS log entry") + ")";
                case "wget" -> "wget(" + string(node, "url", "https://example.com/main.py")
                        + ", " + string(node, "path", "main.py") + ")";
                case "pastebin" -> "pastebin(" + string(node, "paste_id", "abc123")
                        + ", " + string(node, "path", "main.py") + ")";
                default -> throw failure("API_COMPILER_NOT_REGISTERED",
                        "RobotApi operation '" + operation + "' has no compiler handler.", node.id(), null);
            };

            if ("void".equals(resultKind)) {
                emit(node.id(), indent, expression);
                return;
            }

            String resultName = parameter(node, "result", "").strip();
            if (resultName.isEmpty()) {
                emit(node.id(), indent, "log(str(" + expression + "))");
                return;
            }

            Variable target = workflow.variables().stream()
                    .filter(variable -> variable.name().equals(resultName)).findFirst()
                    .orElseThrow(() -> failure("API_RESULT_VARIABLE_MISSING",
                            "Result variable '" + resultName + "' is not declared.", node.id(), "result"));
            emit(node.id(), indent, "_flow_vars[" + FlowExpressionCompiler.pythonString(target.id())
                    + "] = " + expression);
        }

        private String string(Node node, String parameter, String fallback) {
            return FlowExpressionCompiler.pythonString(parameter(node, parameter, fallback));
        }

        private String integer(Node node, String parameter, String fallback) {
            try {
                return Long.toString(Long.parseLong(parameter(node, parameter, fallback)));
            } catch (NumberFormatException exception) {
                throw failure("PARAMETER_INVALID", "Parameter '" + parameter + "' must be an integer.",
                        node.id(), parameter);
            }
        }

        private String bool(Node node, String parameter, boolean fallback) {
            String value = parameter(node, parameter, Boolean.toString(fallback));
            if ("true".equalsIgnoreCase(value)) return "True";
            if ("false".equalsIgnoreCase(value)) return "False";
            throw failure("PARAMETER_INVALID", "Parameter '" + parameter + "' must be true or false.",
                    node.id(), parameter);
        }

        private String compileIf(Node node, int indent, int depth) {
            String yes = target(node.id(), "true");
            String no = target(node.id(), "false");
            List<String> heads = new ArrayList<>();
            if (yes != null) heads.add(yes);
            if (no != null) heads.add(no);
            String merge = findNearestJoin(heads, "IF_MERGE");
            if (merge == null) throw failure("IF_MERGE_MISSING", "If branches do not meet at an If Merge node.", node.id(), null);

            String condition;
            try {
                condition = FlowExpressionCompiler.compile(parameter(node, "condition", "True"), workflow.variables());
            } catch (IllegalArgumentException exception) {
                throw failure("EXPRESSION_INVALID", "If condition: " + exception.getMessage(), node.id(), "condition");
            }
            emit(node.id(), indent, "if " + condition + ":");
            int trueStartLine = line;
            compileSequence(yes, merge, indent + 1, depth + 1);
            if (line == trueStartLine) emit(node.id(), indent + 1, "pass");
            if (no != null) {
                emit(node.id(), indent, "else:");
                int falseStartLine = line;
                compileSequence(no, merge, indent + 1, depth + 1);
                if (line == falseStartLine) emit(node.id(), indent + 1, "pass");
            }
            if (!compiledNodes.add(merge)) {
                throw failure("NODE_REUSED", "If Merge is shared by another control region.", merge, null);
            }
            emit(node.id(), indent, "# end if");
            return target(merge, "next");
        }

        private String compileFor(Node node, int indent, int depth) {
            String body = target(node.id(), "body");
            String done = target(node.id(), "done");
            String loopEnd = findMatchingLoopEnd(body, node.id());
            if (loopEnd == null) throw failure("LOOP_END_INVALID", "Repeat body has no matching Loop End.", node.id(), "continue");

            long count;
            try {
                count = Long.parseLong(parameter(node, "value", "10"));
            } catch (NumberFormatException exception) {
                throw failure("PARAMETER_INVALID", "Repeat iterations must be an integer.", node.id(), "value");
            }
            String index = "_flow_i_" + safeIdentifier(node.id());
            emit(node.id(), indent, "for " + index + " in range(" + count + "):");
            emit(node.id(), indent + 1, "_flow_tick()");
            compileSequence(body, loopEnd, indent + 1, depth + 1);
            markLoopEnd(node, loopEnd, indent + 1);
            emit(node.id(), indent, "# end repeat");
            return done;
        }

        private String compileWhile(Node node, int indent, int depth) {
            String body = target(node.id(), "body");
            String done = target(node.id(), "done");
            String loopEnd = findMatchingLoopEnd(body, node.id());
            if (loopEnd == null) throw failure("LOOP_END_INVALID", "While body has no matching Loop End.", node.id(), "continue");

            String condition;
            try {
                condition = FlowExpressionCompiler.compile(parameter(node, "condition", "False"), workflow.variables());
            } catch (IllegalArgumentException exception) {
                throw failure("EXPRESSION_INVALID", "While condition: " + exception.getMessage(), node.id(), "condition");
            }
            emit(node.id(), indent, "while " + condition + ":");
            emit(node.id(), indent + 1, "_flow_tick()");
            compileSequence(body, loopEnd, indent + 1, depth + 1);
            markLoopEnd(node, loopEnd, indent + 1);
            emit(node.id(), indent, "# end while");
            return done;
        }

        private String compileTry(Node node, int indent, int depth) {
            String tryHead = target(node.id(), "try");
            String exceptHead = target(node.id(), "except");
            String finallyHead = target(node.id(), "finally");
            List<String> heads = new ArrayList<>();
            if (tryHead != null) heads.add(tryHead);
            if (exceptHead != null) heads.add(exceptHead);
            if (finallyHead != null) heads.add(finallyHead);
            String merge = findNearestJoin(heads, "TRY_MERGE");
            if (merge == null) throw failure("TRY_MERGE_MISSING", "Try paths do not meet at a Try Merge node.", node.id(), null);

            emit(node.id(), indent, "try:");
            int tryStartLine = line;
            compileSequence(tryHead, merge, indent + 1, depth + 1);
            if (line == tryStartLine) emit(node.id(), indent + 1, "pass");
            if (exceptHead != null) {
                emit(node.id(), indent, "except Exception as _flow_error:");
                int catchStartLine = line;
                compileSequence(exceptHead, merge, indent + 1, depth + 1);
                if (line == catchStartLine) emit(node.id(), indent + 1, "pass");
            }
            if (finallyHead != null) {
                emit(node.id(), indent, "finally:");
                int finallyStartLine = line;
                compileSequence(finallyHead, merge, indent + 1, depth + 1);
                if (line == finallyStartLine) emit(node.id(), indent + 1, "pass");
            }
            if (!compiledNodes.add(merge)) {
                throw failure("NODE_REUSED", "Try Merge is shared by another control region.", merge, null);
            }
            emit(node.id(), indent, "# end try");
            return target(merge, "next");
        }

        private void markLoopEnd(Node loop, String loopEndId, int indent) {
            if (!compiledNodes.add(loopEndId)) {
                throw failure("NODE_REUSED", "Loop End belongs to more than one loop.", loopEndId, null);
            }
            emit(loopEndId, indent, "# loop body complete");
        }

        private String findMatchingLoopEnd(String bodyHead, String loopId) {
            if (bodyHead == null) return null;
            Set<String> seen = new HashSet<>();
            Deque<String> queue = new ArrayDeque<>();
            List<String> matches = new ArrayList<>();
            queue.add(bodyHead);
            while (!queue.isEmpty()) {
                String current = queue.removeFirst();
                if (!seen.add(current)) continue;
                Node node = nodes.get(current);
                if (node == null) continue;
                if ("LOOP_END".equals(node.typeId())) {
                    if (loopId.equals(target(current, "continue"))) matches.add(current);
                    continue;
                }
                if (("FOR".equals(node.typeId()) || "WHILE".equals(node.typeId())) && !loopId.equals(current)) {
                    String after = target(current, "done");
                    if (after != null) queue.addLast(after);
                    continue;
                }
                for (Connection edge : outgoing.getOrDefault(current, List.of())) {
                    if (!isLoopBackEdge(edge)) queue.addLast(edge.toNodeId());
                }
            }
            return matches.size() == 1 ? matches.get(0) : null;
        }

        private String findNearestJoin(List<String> heads, String typeId) {
            if (heads.isEmpty()) return null;
            List<Map<String, Integer>> distances = heads.stream().map(this::distancesFrom).toList();
            Set<String> candidates = new HashSet<>(distances.get(0).keySet());
            for (int index = 1; index < distances.size(); index++) candidates.retainAll(distances.get(index).keySet());
            return candidates.stream().filter(id -> nodes.containsKey(id) && typeId.equals(nodes.get(id).typeId()))
                    .min(java.util.Comparator.comparingInt(id ->
                            distances.stream().mapToInt(map -> map.getOrDefault(id, 1_000_000)).sum()))
                    .orElse(null);
        }

        private Map<String, Integer> distancesFrom(String first) {
            Map<String, Integer> distances = new HashMap<>();
            Deque<String> queue = new ArrayDeque<>();
            distances.put(first, 0);
            queue.add(first);
            while (!queue.isEmpty()) {
                String current = queue.removeFirst();
                int nextDistance = distances.get(current) + 1;
                for (Connection edge : outgoing.getOrDefault(current, List.of())) {
                    if (isLoopBackEdge(edge)) continue;
                    if (distances.putIfAbsent(edge.toNodeId(), nextDistance) == null) queue.addLast(edge.toNodeId());
                }
            }
            return distances;
        }

        private boolean isLoopBackEdge(Connection edge) {
            Node sourceNode = nodes.get(edge.fromNodeId());
            Node targetNode = nodes.get(edge.toNodeId());
            return sourceNode != null && targetNode != null && "LOOP_END".equals(sourceNode.typeId())
                    && "continue".equals(edge.outputPortId())
                    && ("FOR".equals(targetNode.typeId()) || "WHILE".equals(targetNode.typeId()))
                    && "continue".equals(edge.inputPortId());
        }

        private String target(String sourceId, String outputId) {
            for (Connection edge : outgoing.getOrDefault(sourceId, List.of())) {
                if (edge.outputPortId().equals(outputId)) return edge.toNodeId();
            }
            return null;
        }

        private String parameter(Node node, String key, String fallback) {
            return node.parameter(key, fallback);
        }

        private String number(Node node, String key, String fallback) {
            double parsed = Double.parseDouble(parameter(node, key, fallback));
            if (!Double.isFinite(parsed)) throw failure("PARAMETER_INVALID",
                    "Numeric parameter must be finite.", node.id(), key);
            return Double.toString(parsed);
        }

        private boolean isControlNode(String type) {
            return "IF".equals(type) || "FOR".equals(type) || "WHILE".equals(type) || "TRY".equals(type);
        }

        private String safeIdentifier(String value) {
            return value.replaceAll("[^A-Za-z0-9_]", "_");
        }

        private void emit(String nodeId, int indent, String code) {
            source.append("    ".repeat(Math.max(0, indent))).append(code).append('\n');
            sourceMap.put(line++, nodeId);
            if (source.length() > options.maxGeneratedCharacters()) {
                throw failure("GENERATED_SOURCE_LIMIT",
                        "Generated Python exceeds the " + options.maxGeneratedCharacters() + " character limit.",
                        nodeId, null);
            }
        }

        private FlowCompilationException failure(String code, String message, String nodeId, String portId) {
            List<FlowDiagnostic> all = new ArrayList<>(diagnostics);
            all.add(FlowDiagnostic.error(code, message, nodeId, portId));
            return new FlowCompilationException(all);
        }
    }
}
