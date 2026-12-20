package dev.silverwall.programmablerobot.flow.compiler;

import dev.silverwall.programmablerobot.flow.model.Connection;
import dev.silverwall.programmablerobot.flow.model.FlowDataType;
import dev.silverwall.programmablerobot.flow.model.Node;
import dev.silverwall.programmablerobot.flow.model.Variable;
import dev.silverwall.programmablerobot.flow.model.Workflow;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeRegistry;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.validation.FlowDiagnostic;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FlowCompilerTest {
    @Test
    void compilesLegacyNodesAndMapsGeneratedLinesBackToNodes() {
        Workflow workflow = new Workflow("legacy", "Legacy sequence");
        add(workflow, "start", "START");
        add(workflow, "say", "SAY", Map.of("value", "Hello 'robot'"));
        add(workflow, "wait", "WAIT", Map.of("value", "1.5"));
        connect(workflow, "start", "next", "say", "in");
        connect(workflow, "say", "next", "wait", "in");

        FlowCompilationResult compiled = new FlowCompiler().compile(workflow);
        assertTrue(compiled.source().contains("say('Hello \\'robot\\'')"));
        assertTrue(compiled.source().contains("sleep(1.5)"));

        int sayLine = lineOf(compiled.source(), "say('Hello \\'robot\\'')");
        assertEquals("say", compiled.nodeIdForLine(sayLine).orElseThrow());
    }

    @Test
    void compilesEveryRegisteredRobotApiNodeThroughTheRuntimeAliases() {
        Workflow workflow = new Workflow("api-catalog", "Robot API catalog");
        add(workflow, "start", "START");

        String previous = "start";
        int index = 0;
        for (FlowNodeType type : FlowNodeRegistry.builtIns().all()) {
            if (!type.compilerKey().startsWith("api.")) continue;
            String nodeId = "api_" + index++ + "_" + type.id().toLowerCase(java.util.Locale.ROOT);
            add(workflow, nodeId, type.id());
            connect(workflow, previous, "next", nodeId, "in");
            previous = nodeId;
        }

        FlowCompilationResult compiled = new FlowCompiler().compile(workflow);
        assertEquals(47, index);
        for (Node node : workflow.nodes()) {
            if (node.id().startsWith("api_")) {
                assertTrue(compiled.lineToNodeId().containsValue(node.id()),
                        () -> "Missing source map entry for " + node.id());
            }
        }
        assertTrue(compiled.source().contains("walk_force('forward')"));
        assertTrue(compiled.source().contains("move_to(0, 64, 0, 30)"));
        assertTrue(compiled.source().contains("craft('minecraft:oak_planks', 1)"));
        assertTrue(compiled.source().contains("retry_action('move', '', 3, 10)"));
        assertTrue(compiled.source().contains("recover('stop')"));
        assertTrue(compiled.source().contains("gps_mark('base')"));
        assertTrue(compiled.source().contains("route_follow('patrol', 30)"));
        assertTrue(compiled.source().contains("scan_blocks('minecraft:stone', 16)"));
        assertTrue(compiled.source().contains("scan_entities(16)"));
        assertTrue(compiled.source().contains("name('Robot')"));
        assertTrue(compiled.source().contains("pastebin('abc123', 'main.py')"));
        assertTrue(compiled.source().contains("log(str("));
    }

    @Test
    void storesRobotApiReturnValuesInDeclaredTypedVariables() {
        Workflow workflow = new Workflow("api-result", "API result");
        workflow.addVariable(new Variable("var-battery", "battery_level", FlowDataType.NUMBER, "0"));
        workflow.addVariable(new Variable("var-charging", "charging", FlowDataType.BOOL, "false"));
        add(workflow, "start", "START");
        add(workflow, "battery", "BATTERY", Map.of("result", "battery_level"));
        add(workflow, "charging", "IS_CHARGING", Map.of("result", "charging"));
        connect(workflow, "start", "next", "battery", "in");
        connect(workflow, "battery", "next", "charging", "in");

        FlowCompilationResult compiled = new FlowCompiler().compile(workflow);
        assertTrue(compiled.source().contains("_flow_vars['var-battery'] = battery()"));
        assertTrue(compiled.source().contains("_flow_vars['var-charging'] = ischarging()"));
        assertEquals("battery", compiled.nodeIdForLine(lineOf(compiled.source(),
                "_flow_vars['var-battery'] = battery()")).orElseThrow());
    }

    @Test
    void compilesSetVariableStatementsAndMapsThemToTheSetNode() {
        Workflow workflow = new Workflow("variables", "Set variable");
        workflow.addVariable(new Variable("var-counter", "counter", FlowDataType.NUMBER, "0"));
        add(workflow, "start", "START");
        add(workflow, "set", "SET", Map.of("name", "counter", "value", "counter + 1"));
        connect(workflow, "start", "next", "set", "in");

        FlowCompilationResult compiled = new FlowCompiler().compile(workflow);
        assertTrue(compiled.source().contains("_flow_vars['var-counter'] = (_flow_vars['var-counter'] + 1)"));
        assertEquals("set", compiled.nodeIdForLine(lineOf(compiled.source(),
                "_flow_vars['var-counter'] = (_flow_vars['var-counter'] + 1)")).orElseThrow());
    }

    @Test
    void compilesIfElseWithWorkflowVariables() {
        Workflow workflow = new Workflow("branch", "Branch");
        workflow.addVariable(new Variable("var-battery", "battery", FlowDataType.NUMBER, "50"));
        add(workflow, "start", "START");
        add(workflow, "if", "IF", Map.of("condition", "battery > 20 and battery < 90"));
        add(workflow, "yes", "SAY", Map.of("value", "safe"));
        add(workflow, "no", "SAY", Map.of("value", "low"));
        add(workflow, "merge", "IF_MERGE");
        add(workflow, "done", "SAY", Map.of("value", "complete"));
        connect(workflow, "start", "next", "if", "in");
        connect(workflow, "if", "true", "yes", "in");
        connect(workflow, "if", "false", "no", "in");
        connect(workflow, "yes", "next", "merge", "true");
        connect(workflow, "no", "next", "merge", "false");
        connect(workflow, "merge", "next", "done", "in");

        FlowCompilationResult compiled = new FlowCompiler().compile(workflow);
        assertTrue(compiled.source().contains("if ((_flow_vars['var-battery'] > 20) and (_flow_vars['var-battery'] < 90)):"));
        assertTrue(compiled.source().contains("else:"));
        assertTrue(compiled.source().contains("_flow_vars['var-battery'] = 50.0"));
        assertTrue(compiled.lineToNodeId().containsValue("if"));
        assertTrue(compiled.lineToNodeId().containsValue("yes"));
        assertTrue(compiled.lineToNodeId().containsValue("no"));
    }

    @Test
    void compilesRepeatAndWhileWithSharedIterationGuard() {
        Workflow repeat = new Workflow("repeat", "Repeat");
        add(repeat, "start", "START");
        add(repeat, "loop", "FOR", Map.of("value", "3"));
        add(repeat, "body", "SAY");
        add(repeat, "end", "LOOP_END");
        add(repeat, "done", "SAY");
        connect(repeat, "start", "next", "loop", "in");
        connect(repeat, "loop", "body", "body", "in");
        connect(repeat, "body", "next", "end", "in");
        connect(repeat, "end", "continue", "loop", "continue");
        connect(repeat, "loop", "done", "done", "in");

        FlowCompilationResult compiledRepeat = new FlowCompiler().compile(repeat);
        assertTrue(compiledRepeat.source().contains("range(3):"));
        assertTrue(compiledRepeat.source().contains("_flow_tick()"));

        Workflow whileWorkflow = new Workflow("while", "While");
        whileWorkflow.addVariable(new Variable("var-count", "count", FlowDataType.NUMBER, "0"));
        add(whileWorkflow, "start", "START");
        add(whileWorkflow, "loop", "WHILE", Map.of("condition", "count < 4"));
        add(whileWorkflow, "body", "SET", Map.of("name", "count", "value", "count + 1"));
        add(whileWorkflow, "end", "LOOP_END");
        add(whileWorkflow, "done", "SAY");
        connect(whileWorkflow, "start", "next", "loop", "in");
        connect(whileWorkflow, "loop", "body", "body", "in");
        connect(whileWorkflow, "body", "next", "end", "in");
        connect(whileWorkflow, "end", "continue", "loop", "continue");
        connect(whileWorkflow, "loop", "done", "done", "in");

        FlowCompilationResult compiledWhile = new FlowCompiler().compile(whileWorkflow);
        assertTrue(compiledWhile.source().contains("while (_flow_vars['var-count'] < 4):"));
        assertTrue(compiledWhile.source().contains("_flow_tick()"));
        assertTrue(compiledWhile.source().contains("_flow_vars['var-count'] = (_flow_vars['var-count'] + 1)"));
    }

    @Test
    void compilesEmptyIfAndTryBranchesAsValidPythonPassStatements() {
        Workflow conditional = new Workflow("empty-if", "Empty branch");
        add(conditional, "start", "START");
        add(conditional, "if", "IF");
        add(conditional, "merge", "IF_MERGE");
        connect(conditional, "start", "next", "if", "in");
        connect(conditional, "if", "true", "merge", "true");
        FlowCompilationResult compiledIf = new FlowCompiler().compile(conditional);
        assertTrue(compiledIf.source().contains("if True:\n    pass"));

        Workflow protectedFlow = new Workflow("empty-try", "Empty try");
        add(protectedFlow, "start", "START");
        add(protectedFlow, "try", "TRY");
        add(protectedFlow, "merge", "TRY_MERGE");
        connect(protectedFlow, "start", "next", "try", "in");
        connect(protectedFlow, "try", "try", "merge", "try");
        connect(protectedFlow, "try", "finally", "merge", "finally");
        FlowCompilationResult compiledTry = new FlowCompiler().compile(protectedFlow);
        assertTrue(compiledTry.source().contains("try:\n    pass"));
        assertTrue(compiledTry.source().contains("finally:\n    pass"));
    }

    @Test
    void compilesTryCatchFinallyAsStructuredPython() {
        Workflow workflow = new Workflow("try", "Try catch");
        add(workflow, "start", "START");
        add(workflow, "try", "TRY");
        add(workflow, "work", "SAY", Map.of("value", "work"));
        add(workflow, "catch", "SAY", Map.of("value", "caught"));
        add(workflow, "finally", "SAY", Map.of("value", "cleanup"));
        add(workflow, "merge", "TRY_MERGE");
        add(workflow, "done", "SAY", Map.of("value", "done"));
        connect(workflow, "start", "next", "try", "in");
        connect(workflow, "try", "try", "work", "in");
        connect(workflow, "try", "except", "catch", "in");
        connect(workflow, "try", "finally", "finally", "in");
        connect(workflow, "work", "next", "merge", "try");
        connect(workflow, "catch", "next", "merge", "except");
        connect(workflow, "finally", "next", "merge", "finally");
        connect(workflow, "merge", "next", "done", "in");

        FlowCompilationResult compiled = new FlowCompiler().compile(workflow);
        assertTrue(compiled.source().contains("try:"));
        assertTrue(compiled.source().contains("except Exception as _flow_error:"));
        assertTrue(compiled.source().contains("finally:"));
        assertTrue(compiled.lineToNodeId().containsValue("work"));
        assertTrue(compiled.lineToNodeId().containsValue("catch"));
        assertTrue(compiled.lineToNodeId().containsValue("finally"));
    }

    @Test
    void rejectsFunctionCallsAndUnknownVariablesInConditions() {
        assertThrows(IllegalArgumentException.class,
                () -> FlowExpressionCompiler.compile("robot.name()", java.util.List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> FlowExpressionCompiler.compile("not_declared > 2", java.util.List.of()));
                assertThrows(IllegalArgumentException.class,
                () -> FlowExpressionCompiler.compile("2 ** 1000000", java.util.List.of()));
        assertEquals("((True and (4 >= 2)) or False)",
                FlowExpressionCompiler.compile("true and 4 >= 2 or false", java.util.List.of()));
    }

    @Test
    void rejectsConditionsAndAssignmentsWithIncompatibleTypes() {
        assertThrows(IllegalArgumentException.class,
                () -> FlowExpressionCompiler.compile("42", java.util.List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> FlowExpressionCompiler.compileAssignment("true", java.util.List.of(),
                        FlowDataType.NUMBER));
        assertEquals("str(12)", FlowExpressionCompiler.compileAssignment("12",
                java.util.List.of(), FlowDataType.STRING));
    }

    @Test
    void refusesGraphsThatFailValidation() {
        Workflow workflow = new Workflow("bad", "Bad");
        add(workflow, "start", "START");
        add(workflow, "if", "IF", Map.of("condition", "robot.name()"));
        add(workflow, "yes", "SAY");
        add(workflow, "merge", "IF_MERGE");
        connect(workflow, "start", "next", "if", "in");
        connect(workflow, "if", "true", "yes", "in");
        connect(workflow, "yes", "next", "merge", "true");

        FlowCompilationException exception = assertThrows(FlowCompilationException.class,
                () -> new FlowCompiler().compile(workflow));
        assertTrue(exception.diagnostics().stream().anyMatch(item -> "EXPRESSION_INVALID".equals(item.code())
                && item.severity() == FlowDiagnostic.Severity.ERROR));
    }

    private static void add(Workflow workflow, String id, String type) {
        add(workflow, id, type, Map.of());
    }

    private static void add(Workflow workflow, String id, String type, Map<String, String> overrides) {
        FlowNodeType definition = FlowNodeRegistry.builtIns().require(type);
        Map<String, String> values = new LinkedHashMap<>();
        definition.parameters().forEach(parameter -> values.put(parameter.id(), parameter.defaultValue()));
        values.putAll(overrides);
        workflow.addNode(new Node(id, type, 0, 0, definition.ports(), values));
    }

    private static void connect(Workflow workflow, String from, String output, String to, String input) {
        workflow.addConnection(new Connection(from, output, to, input));
    }

    private static int lineOf(String source, String searched) {
        String[] lines = source.split("\n");
        for (int index = 0; index < lines.length; index++) {
            if (lines[index].equals(searched)) return index + 1;
        }
        throw new AssertionError("Generated source line not found: " + searched);
    }
}
