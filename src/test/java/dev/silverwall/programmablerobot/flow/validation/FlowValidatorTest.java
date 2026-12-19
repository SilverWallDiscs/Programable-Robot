package dev.silverwall.programmablerobot.flow.validation;

import dev.silverwall.programmablerobot.flow.model.Connection;
import dev.silverwall.programmablerobot.flow.model.Node;
import dev.silverwall.programmablerobot.flow.model.Workflow;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeRegistry;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FlowValidatorTest {
    @Test
    void acceptsAValidLegacyChain() {
        Workflow workflow = new Workflow("valid", "Valid chain");
        add(workflow, "start", "START");
        add(workflow, "move", "MOVE");
        add(workflow, "wait", "WAIT");
        connect(workflow, "start", "next", "move", "in");
        connect(workflow, "move", "next", "wait", "in");

        FlowValidationResult result = new FlowValidator().validate(workflow);
        assertFalse(result.hasErrors(), () -> result.diagnostics().toString());
        assertEquals(0, result.warningCount());
    }

    @Test
    void reportsMissingRequiredInputsAndInvalidTypedParameters() {
        Workflow workflow = new Workflow("invalid", "Invalid parameters");
        add(workflow, "start", "START");
        add(workflow, "wait", "WAIT", Map.of("value", "NaN"));

        FlowValidationResult result = new FlowValidator().validate(workflow);
        assertTrue(result.diagnostics().stream().anyMatch(item -> "REQUIRED_INPUT".equals(item.code())));
        assertTrue(result.diagnostics().stream().anyMatch(item -> "PARAMETER_INVALID".equals(item.code())));
    }

    @Test
    void rejectsArbitraryCyclesButAcceptsExplicitStructuredLoops() {
        Workflow broken = new Workflow("cycle", "Unstructured cycle");
        add(broken, "start", "START");
        add(broken, "a", "MOVE");
        add(broken, "b", "MOVE");
        connect(broken, "start", "next", "a", "in");
        connect(broken, "a", "next", "b", "in");
        connect(broken, "b", "next", "a", "in");

        FlowValidationResult brokenResult = new FlowValidator().validate(broken);
        assertTrue(brokenResult.diagnostics().stream().anyMatch(item -> "FLOW_CYCLE".equals(item.code())));

        Workflow loop = new Workflow("loop", "Explicit loop");
        add(loop, "start", "START");
        add(loop, "while", "WHILE");
        add(loop, "body", "SAY");
        add(loop, "end", "LOOP_END");
        add(loop, "done", "SAY");
        connect(loop, "start", "next", "while", "in");
        connect(loop, "while", "body", "body", "in");
        connect(loop, "body", "next", "end", "in");
        connect(loop, "end", "continue", "while", "continue");
        connect(loop, "while", "done", "done", "in");

        FlowValidationResult loopResult = new FlowValidator().validate(loop);
        assertFalse(loopResult.hasErrors(), () -> loopResult.diagnostics().toString());
    }

    @Test
    void rejectsLoopEndsThatDoNotBelongToALoopBody() {
        Workflow workflow = new Workflow("orphan-loop-end", "Orphan loop end");
        add(workflow, "start", "START");
        add(workflow, "loop", "WHILE");
        add(workflow, "body", "SAY");
        add(workflow, "end", "LOOP_END");
        add(workflow, "done", "SAY");
        add(workflow, "orphanEnd", "LOOP_END");
        connect(workflow, "start", "next", "loop", "in");
        connect(workflow, "loop", "body", "body", "in");
        connect(workflow, "body", "next", "end", "in");
        connect(workflow, "end", "continue", "loop", "continue");
        connect(workflow, "loop", "done", "done", "in");

        FlowValidationResult result = new FlowValidator().validate(workflow);
        assertTrue(result.diagnostics().stream().anyMatch(item -> "LOOP_END_ORPHAN".equals(item.code())));
    }

    @Test
    void rejectsBranchesConnectedToTheWrongMergeInput() {
        Workflow workflow = new Workflow("wrong-merge", "Wrong merge input");
        add(workflow, "start", "START");
        add(workflow, "if", "IF");
        add(workflow, "true", "SAY");
        add(workflow, "false", "SAY");
        add(workflow, "merge", "IF_MERGE");
        connect(workflow, "start", "next", "if", "in");
        connect(workflow, "if", "true", "true", "in");
        connect(workflow, "if", "false", "false", "in");
        connect(workflow, "true", "next", "merge", "false");
        connect(workflow, "false", "next", "merge", "true");

        FlowValidationResult result = new FlowValidator().validate(workflow);
        assertTrue(result.diagnostics().stream().anyMatch(item -> "MERGE_INPUT_MISMATCH".equals(item.code())));
    }

    @Test
    void warnsAboutNodesThatCannotBeReachedFromStart() {
        Workflow workflow = new Workflow("orphan", "Orphan");
        add(workflow, "start", "START");
        add(workflow, "orphan", "MOVE");

        FlowValidationResult result = new FlowValidator().validate(workflow);
        assertTrue(result.diagnostics().stream().anyMatch(item -> "ORPHAN_NODE".equals(item.code())));
    }

    @Test
    void checksRobotApiResultVariableNamesAndTypes() {
        Workflow missing = new Workflow("api-missing", "Missing result variable");
        add(missing, "start", "START");
        add(missing, "battery", "BATTERY", Map.of("result", "power"));
        connect(missing, "start", "next", "battery", "in");
        FlowValidationResult missingResult = new FlowValidator().validate(missing);
        assertTrue(missingResult.diagnostics().stream()
                .anyMatch(item -> "API_RESULT_VARIABLE_MISSING".equals(item.code())));

        Workflow wrongType = new Workflow("api-wrong-type", "Wrong result type");
        wrongType.addVariable(new dev.silverwall.programmablerobot.flow.model.Variable(
                "var-power", "power", dev.silverwall.programmablerobot.flow.model.FlowDataType.STRING, ""));
        add(wrongType, "start", "START");
        add(wrongType, "battery", "BATTERY", Map.of("result", "power"));
        connect(wrongType, "start", "next", "battery", "in");
        FlowValidationResult wrongTypeResult = new FlowValidator().validate(wrongType);
        assertTrue(wrongTypeResult.diagnostics().stream()
                .anyMatch(item -> "API_RESULT_TYPE_MISMATCH".equals(item.code())));

        Workflow valid = new Workflow("api-valid", "Valid result");
        valid.addVariable(new dev.silverwall.programmablerobot.flow.model.Variable(
                "var-power", "power", dev.silverwall.programmablerobot.flow.model.FlowDataType.NUMBER, "0"));
        add(valid, "start", "START");
        add(valid, "battery", "BATTERY", Map.of("result", "power"));
        connect(valid, "start", "next", "battery", "in");
        assertFalse(new FlowValidator().validate(valid).hasErrors());
    }

    @Test
    void validatesVariableAssignmentsAgainstDeclaredVariables() {
        Workflow workflow = new Workflow("vars", "Variable assignment");
        workflow.addVariable(new dev.silverwall.programmablerobot.flow.model.Variable(
                "var-count", "count", dev.silverwall.programmablerobot.flow.model.FlowDataType.NUMBER, "0"));
        add(workflow, "start", "START");
        add(workflow, "set", "SET", Map.of("name", "missing", "value", "count + 1"));
        connect(workflow, "start", "next", "set", "in");

        FlowValidationResult result = new FlowValidator().validate(workflow);
        assertTrue(result.diagnostics().stream().anyMatch(item -> "VARIABLE_NOT_FOUND".equals(item.code())));
    }

    @Test
    void rejectsAssignmentsWithWrongVariableTypes() {
        Workflow workflow = new Workflow("typed-set", "Typed set");
        workflow.addVariable(new dev.silverwall.programmablerobot.flow.model.Variable(
                "var-count", "count", dev.silverwall.programmablerobot.flow.model.FlowDataType.NUMBER, "0"));
        add(workflow, "start", "START");
        add(workflow, "set", "SET", Map.of("name", "count", "value", "'not a number'"));
        connect(workflow, "start", "next", "set", "in");

        FlowValidationResult result = new FlowValidator().validate(workflow);
        assertTrue(result.diagnostics().stream().anyMatch(item -> "EXPRESSION_INVALID".equals(item.code())));
    }

    @Test
    void reportsMissingTryBodyWithoutThrowingWhenOnlyFinallyIsConnected() {
        Workflow workflow = new Workflow("missing-try", "Missing try body");
        add(workflow, "start", "START");
        add(workflow, "try", "TRY");
        add(workflow, "cleanup", "SAY");
        add(workflow, "merge", "TRY_MERGE");
        connect(workflow, "start", "next", "try", "in");
        connect(workflow, "try", "finally", "cleanup", "in");
        connect(workflow, "cleanup", "next", "merge", "finally");

        FlowValidationResult result = new FlowValidator().validate(workflow);
        assertTrue(result.hasErrors());
        assertTrue(result.diagnostics().stream().anyMatch(item -> "TRY_BODY_MISSING".equals(item.code())));
    }

    @Test
    void rejectsUnsafeExpressionsInsteadOfEmbeddingArbitraryPython() {
        Workflow workflow = new Workflow("unsafe", "Unsafe condition");
        add(workflow, "start", "START");
        add(workflow, "if", "IF", Map.of("condition", "robot.name()"));
        add(workflow, "yes", "SAY");
        add(workflow, "merge", "IF_MERGE");
        connect(workflow, "start", "next", "if", "in");
        connect(workflow, "if", "true", "yes", "in");
        connect(workflow, "yes", "next", "merge", "true");

        FlowValidationResult result = new FlowValidator().validate(workflow);
        assertTrue(result.diagnostics().stream().anyMatch(item -> "EXPRESSION_INVALID".equals(item.code())));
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
}
