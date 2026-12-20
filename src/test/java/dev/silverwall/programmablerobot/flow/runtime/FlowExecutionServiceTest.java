package dev.silverwall.programmablerobot.flow.runtime;

import dev.silverwall.programmablerobot.flow.compiler.FlowCompilationException;
import dev.silverwall.programmablerobot.flow.compiler.FlowCompilerOptions;
import dev.silverwall.programmablerobot.flow.model.Connection;
import dev.silverwall.programmablerobot.flow.model.FlowLimits;
import dev.silverwall.programmablerobot.flow.model.FlowDataType;
import dev.silverwall.programmablerobot.flow.model.Variable;
import dev.silverwall.programmablerobot.flow.compiler.FlowModuleLimits;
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


    @Test
    void compilesTypedSubworkflowInputsAndOutputsFromTheRobotWorkspace() {
        Workflow increment = new Workflow("increment", "Increment");
        increment.addVariable(new Variable("input", "in_value", FlowDataType.NUMBER, "0"));
        increment.addVariable(new Variable("output", "out_result", FlowDataType.NUMBER, "0"));
        add(increment, "start", "START");
        add(increment, "set", "SET", Map.of("name", "out_result", "value", "in_value + 1"));
        increment.addConnection(new Connection("start", "next", "set", "in"));

        Workflow root = new Workflow("root", "Root");
        root.addVariable(new Variable("source", "value", FlowDataType.NUMBER, "41"));
        root.addVariable(new Variable("target", "answer", FlowDataType.NUMBER, "0"));
        add(root, "start", "START");
        add(root, "call", "SUBWORKFLOW", Map.of(
                "module", "modules/increment.rflow",
                "inputs", "value=value",
                "outputs", "result=answer"));
        root.addConnection(new Connection("start", "next", "call", "in"));

        Map<String, String> files = Map.of(
                "modules/increment.rflow", FlowSerializer.serializeForStorage(increment));
        FlowExecutionService.PreparedFlow prepared = FlowExecutionService.prepare(
                FlowSerializer.serializeForStorage(root), FlowLimits.DEFAULT, FlowCompilerOptions.DEFAULT, files::get);

        assertTrue(prepared.compilation().source().contains("def __robos_module_"));
        assertTrue(prepared.compilation().source().contains("_flow_arg_0"));
        assertTrue(prepared.compilation().source().contains("_flow_module_result_call"));
        assertTrue(prepared.compilation().lineToNodeId().containsValue("set"));
        assertTrue(prepared.compilation().lineToNodeId().containsValue("call"));
    }

    @Test
    void compilesNestedModulesInDependencyOrder() {
        Workflow inner = new Workflow("inner", "Inner");
        inner.addVariable(new Variable("in", "in_value", FlowDataType.NUMBER, "0"));
        inner.addVariable(new Variable("out", "out_answer", FlowDataType.NUMBER, "0"));
        add(inner, "start", "START");
        add(inner, "set", "SET", Map.of("name", "out_answer", "value", "in_value + 1"));
        inner.addConnection(new Connection("start", "next", "set", "in"));

        Workflow outer = new Workflow("outer", "Outer");
        outer.addVariable(new Variable("in", "in_value", FlowDataType.NUMBER, "0"));
        outer.addVariable(new Variable("out", "out_result", FlowDataType.NUMBER, "0"));
        add(outer, "start", "START");
        add(outer, "nested", "SUBWORKFLOW", Map.of(
                "module", "modules/inner.rflow",
                "inputs", "value=in_value",
                "outputs", "answer=out_result"));
        outer.addConnection(new Connection("start", "next", "nested", "in"));

        Workflow root = new Workflow("root", "Root");
        root.addVariable(new Variable("n", "number", FlowDataType.NUMBER, "9"));
        root.addVariable(new Variable("r", "result", FlowDataType.NUMBER, "0"));
        add(root, "start", "START");
        add(root, "outer", "SUBWORKFLOW", Map.of(
                "module", "modules/outer.rflow",
                "inputs", "value=number",
                "outputs", "result=result"));
        root.addConnection(new Connection("start", "next", "outer", "in"));

        Map<String, String> files = Map.of(
                "modules/inner.rflow", FlowSerializer.serializeForStorage(inner),
                "modules/outer.rflow", FlowSerializer.serializeForStorage(outer));
        FlowExecutionService.PreparedFlow prepared = FlowExecutionService.prepare(
                FlowSerializer.serializeForStorage(root), FlowLimits.DEFAULT, FlowCompilerOptions.DEFAULT, files::get);

        String generated = prepared.compilation().source();
        int firstDefinition = generated.indexOf("def __robos_module_");
        int secondDefinition = generated.indexOf("def __robos_module_", firstDefinition + 4);
        assertTrue(firstDefinition >= 0);
        assertTrue(secondDefinition > firstDefinition);
        assertTrue(generated.contains("_flow_arg_0"));
    }

    @Test
    void rejectsMissingModuleFilesAndTraversalPaths() {
        Workflow root = moduleCaller("modules/missing.rflow", "", "");
        assertThrows(FlowCompilationException.class, () -> FlowExecutionService.prepare(
                FlowSerializer.serialize(root), FlowLimits.DEFAULT, FlowCompilerOptions.DEFAULT, ignored -> null));

        Workflow traversal = moduleCaller("modules/../secret.rflow", "", "");
        assertThrows(FlowCompilationException.class, () -> FlowExecutionService.prepare(
                FlowSerializer.serialize(traversal), FlowLimits.DEFAULT, FlowCompilerOptions.DEFAULT,
                ignored -> FlowSerializer.serialize(new Workflow("empty", "Empty"))));
    }

    @Test
    void rejectsCircularModuleDependencies() {
        Workflow a = moduleCaller("modules/b.rflow", "", "");
        Workflow b = moduleCaller("modules/a.rflow", "", "");
        Workflow root = moduleCaller("modules/a.rflow", "", "");
        Map<String, String> files = Map.of(
                "modules/a.rflow", FlowSerializer.serialize(a),
                "modules/b.rflow", FlowSerializer.serialize(b));
        assertThrows(FlowCompilationException.class, () -> FlowExecutionService.prepare(
                FlowSerializer.serialize(root), FlowLimits.DEFAULT, FlowCompilerOptions.DEFAULT, files::get));
    }

    @Test
    void rejectsTypedModuleInterfaceMismatches() {
        Workflow module = new Workflow("typed", "Typed");
        module.addVariable(new Variable("in", "in_count", FlowDataType.NUMBER, "0"));
        add(module, "start", "START");

        Workflow root = new Workflow("root", "Root");
        root.addVariable(new Variable("value", "value", FlowDataType.STRING, "not a number"));
        add(root, "start", "START");
        add(root, "call", "SUBWORKFLOW", Map.of(
                "module", "modules/typed.rflow",
                "inputs", "count=value"));
        root.addConnection(new Connection("start", "next", "call", "in"));

        Map<String, String> files = Map.of("modules/typed.rflow", FlowSerializer.serialize(module));
        assertThrows(FlowCompilationException.class, () -> FlowExecutionService.prepare(
                FlowSerializer.serialize(root), FlowLimits.DEFAULT, FlowCompilerOptions.DEFAULT, files::get));
    }

    @Test
    void rejectsOutputInterfaceTypeMismatch() {
        Workflow module = new Workflow("typed-output", "Typed output");
        module.addVariable(new Variable("out", "out_count", FlowDataType.NUMBER, "0"));
        add(module, "start", "START");

        Workflow root = new Workflow("root", "Root");
        root.addVariable(new Variable("value", "value", FlowDataType.STRING, "text"));
        add(root, "start", "START");
        add(root, "call", "SUBWORKFLOW", Map.of(
                "module", "modules/typed-output.rflow",
                "outputs", "count=value"));
        root.addConnection(new Connection("start", "next", "call", "in"));

        Map<String, String> files = Map.of("modules/typed-output.rflow", FlowSerializer.serialize(module));
        assertThrows(FlowCompilationException.class, () -> FlowExecutionService.prepare(
                FlowSerializer.serialize(root), FlowLimits.DEFAULT, FlowCompilerOptions.DEFAULT, files::get));
    }

    @Test
    void rejectsDependencyDepthAndAggregateByteLimits() {
        Workflow leaf = new Workflow("leaf", "Leaf");
        add(leaf, "start", "START");
        Workflow middle = moduleCaller("modules/leaf.rflow", "", "");
        Workflow root = moduleCaller("modules/middle.rflow", "", "");
        Map<String, String> files = Map.of(
                "modules/middle.rflow", FlowSerializer.serialize(middle),
                "modules/leaf.rflow", FlowSerializer.serialize(leaf));

        assertThrows(FlowCompilationException.class, () -> FlowExecutionService.prepare(
                FlowSerializer.serialize(root), FlowLimits.DEFAULT, FlowCompilerOptions.DEFAULT,
                files::get, new FlowModuleLimits(1, 8, 900, 2_097_152)));
        assertThrows(FlowCompilationException.class, () -> FlowExecutionService.prepare(
                FlowSerializer.serialize(root), FlowLimits.DEFAULT, FlowCompilerOptions.DEFAULT,
                files::get, new FlowModuleLimits(8, 8, 900, 64)));
    }

    @Test
    void enforcesAggregateModuleDepthNodeAndByteLimits() {
        Workflow root = moduleCaller("modules/a.rflow", "", "");
        Workflow child = new Workflow("child", "Child");
        add(child, "start", "START");
        Map<String, String> files = Map.of("modules/a.rflow", FlowSerializer.serialize(child));

        assertThrows(IllegalArgumentException.class, () -> FlowExecutionService.prepare(
                FlowSerializer.serialize(root), FlowLimits.DEFAULT, FlowCompilerOptions.DEFAULT,
                files::get, new FlowModuleLimits(1, 1, 1, 64)));
    }

    private static Workflow moduleCaller(String path, String inputs, String outputs) {
        Workflow workflow = new Workflow("caller", "Caller");
        add(workflow, "start", "START");
        add(workflow, "call", "SUBWORKFLOW", Map.of("module", path, "inputs", inputs, "outputs", outputs));
        workflow.addConnection(new Connection("start", "next", "call", "in"));
        return workflow;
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
