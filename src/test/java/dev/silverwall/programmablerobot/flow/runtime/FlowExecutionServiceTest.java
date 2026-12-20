package dev.silverwall.programmablerobot.flow.runtime;

import dev.silverwall.programmablerobot.flow.compiler.FlowCompilationException;
import dev.silverwall.programmablerobot.flow.compiler.FlowCompilerOptions;
import dev.silverwall.programmablerobot.flow.model.Connection;
import dev.silverwall.programmablerobot.flow.model.FlowLimits;
import dev.silverwall.programmablerobot.flow.model.Node;
import dev.silverwall.programmablerobot.flow.model.Workflow;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeRegistry;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.serialization.FlowSerializer;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FlowExecutionServiceTest {
    @Test
    void serverDeserializesValidGraphAndCompilesItToPython() {
        Workflow workflow = new Workflow("server-run", "Server run");
        add(workflow, "start", "START");
        add(workflow, "say", "SAY", Map.of("value", "compiled on server"));
        workflow.addConnection(new Connection("start", "next", "say", "in"));

        String submitted = FlowSerializer.serializeForStorage(workflow);
        FlowExecutionService.PreparedFlow prepared = FlowExecutionService.prepare(
                submitted, FlowLimits.DEFAULT, FlowCompilerOptions.DEFAULT);

        assertTrue(prepared.compilation().source().contains("say('compiled on server')"));
        assertTrue(prepared.compilation().lineToNodeId().containsValue("say"));
        assertEquals(2, FlowSerializer.deserialize(prepared.storedDocument()).nodes().size());
    }

    @Test
    void rejectsOrdinaryPythonInsteadOfTreatingItAsAWorkflow() {
        assertThrows(IllegalArgumentException.class, () -> FlowExecutionService.prepare(
                "print('client supplied code')", FlowLimits.DEFAULT, FlowCompilerOptions.DEFAULT));
    }

    @Test
    void rejectsPayloadLargerThanTheServerConfiguredLimit() {
        Workflow workflow = new Workflow("large", "Large");
        add(workflow, "start", "START");
        String submitted = FlowSerializer.serialize(workflow);

        FlowLimits smallPayload = new FlowLimits(300, 64, 128);
        assertThrows(IllegalArgumentException.class, () -> FlowExecutionService.prepare(
                submitted, smallPayload, FlowCompilerOptions.DEFAULT));
    }

    @Test
    void enforcesServerNodeLimitBeforeExecution() {
        Workflow workflow = new Workflow("node-limit", "Node limit");
        add(workflow, "start", "START");
        add(workflow, "say", "SAY");
        workflow.addConnection(new Connection("start", "next", "say", "in"));

        FlowLimits oneNode = new FlowLimits(1, 1_048_576, 2_097_152);
        assertThrows(IllegalArgumentException.class, () -> FlowExecutionService.prepare(
                FlowSerializer.serialize(workflow), oneNode, FlowCompilerOptions.DEFAULT));
    }

    @Test
    void enforcesServerNestingDepthLimitBeforeExecution() {
        Workflow workflow = new Workflow("depth-limit", "Depth limit");
        add(workflow, "start", "START");
        add(workflow, "outer_if", "IF");
        add(workflow, "inner_if", "IF");
        add(workflow, "inner_yes", "SAY");
        add(workflow, "inner_no", "SAY");
        add(workflow, "inner_merge", "IF_MERGE");
        add(workflow, "outer_no", "SAY");
        add(workflow, "outer_merge", "IF_MERGE");
        add(workflow, "done", "SAY");

        workflow.addConnection(new Connection("start", "next", "outer_if", "in"));
        workflow.addConnection(new Connection("outer_if", "true", "inner_if", "in"));
        workflow.addConnection(new Connection("inner_if", "true", "inner_yes", "in"));
        workflow.addConnection(new Connection("inner_if", "false", "inner_no", "in"));
        workflow.addConnection(new Connection("inner_yes", "next", "inner_merge", "true"));
        workflow.addConnection(new Connection("inner_no", "next", "inner_merge", "false"));
        workflow.addConnection(new Connection("inner_merge", "next", "outer_merge", "true"));
        workflow.addConnection(new Connection("outer_if", "false", "outer_no", "in"));
        workflow.addConnection(new Connection("outer_no", "next", "outer_merge", "false"));
        workflow.addConnection(new Connection("outer_merge", "next", "done", "in"));

        FlowCompilerOptions shallow = new FlowCompilerOptions(1, 32_000);
        assertThrows(FlowCompilationException.class, () -> FlowExecutionService.prepare(
                FlowSerializer.serialize(workflow), FlowLimits.DEFAULT, shallow));
    }

    @Test
    void enforcesServerGeneratedSourceLimitBeforeExecution() {
        Workflow workflow = new Workflow("source-limit", "Source limit");
        add(workflow, "start", "START");
        String previous = "start";
        for (int index = 0; index < 8; index++) {
            String id = "say_" + index;
            add(workflow, id, "SAY", Map.of("value", "This generated line must count toward the server source budget."));
            workflow.addConnection(new Connection(previous, "next", id, "in"));
            previous = id;
        }

        FlowCompilerOptions smallSource = new FlowCompilerOptions(48, 128);
        assertThrows(FlowCompilationException.class, () -> FlowExecutionService.prepare(
                FlowSerializer.serialize(workflow), FlowLimits.DEFAULT, smallSource));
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
}
