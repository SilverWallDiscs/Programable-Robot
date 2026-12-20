package dev.silverwall.programmablerobot.flow.runtime;

import dev.silverwall.programmablerobot.flow.compiler.FlowCompilerOptions;
import dev.silverwall.programmablerobot.flow.model.FlowLimits;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class RobOSFlowExampleTest {
    @Test
    void stressTestExampleIsAValidCompilableWorkflow() throws IOException {
        FlowExecutionService.PreparedFlow prepared = load("robos-live-debug-stress.rflow");

        assertTrue(prepared.compilation().source().contains("range(20)"));
        assertTrue(prepared.compilation().source().contains("can_move('forward')"));
        assertTrue(prepared.compilation().source().contains("RobOS Flow stress test complete!"));
        assertTrue(prepared.compilation().lineToNodeId().containsValue("repeat"));
        assertTrue(prepared.compilation().lineToNodeId().containsValue("branch"));
        assertTrue(prepared.compilation().lineToNodeId().containsValue("can_move"));
        assertEquals(18, dev.silverwall.programmablerobot.flow.serialization.FlowSerializer
                .deserialize(prepared.storedDocument()).nodes().size());
    }

    @Test
    void failureExampleCompilesAndMapsItsIntentionalErrorToTheSetNode() throws IOException {
        FlowExecutionService.PreparedFlow prepared = load("robos-live-debug-failure.rflow");

        assertTrue(prepared.compilation().source().contains("1 / 0"));
        assertTrue(prepared.compilation().lineToNodeId().containsValue("explode"));
    }

    private FlowExecutionService.PreparedFlow load(String name) throws IOException {
        try (InputStream input = getClass().getResourceAsStream("/flows/" + name)) {
            assertNotNull(input, "Missing Flow example resource: " + name);
            String document = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            return FlowExecutionService.prepare(document, FlowLimits.DEFAULT, FlowCompilerOptions.DEFAULT);
        }
    }
}
