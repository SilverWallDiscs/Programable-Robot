package dev.silverwall.programmablerobot.flow.templates;

import dev.silverwall.programmablerobot.flow.compiler.FlowCompiler;
import dev.silverwall.programmablerobot.flow.model.Workflow;
import dev.silverwall.programmablerobot.flow.serialization.FlowSerializer;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class FlowTemplateCatalogTest {
    @Test
    void everyBundledTemplateIsAValidEditableWorkflow() throws IOException {
        assertEquals(6, FlowTemplateCatalog.all().size());
        for (FlowTemplateCatalog.Template template : FlowTemplateCatalog.all()) {
            String document = FlowTemplateCatalog.readDocument(template.id());
            Workflow workflow = FlowSerializer.deserialize(document);
            assertNotNull(workflow.findNode("start"), template.id());
            assertFalse(workflow.nodes().isEmpty(), template.id());
            assertFalse(new FlowCompiler().compile(workflow).source().isBlank(), template.id());
            assertEquals("template-" + template.id(), workflow.id(), template.id());
        }
    }

    @Test
    void templateCatalogRejectsUnknownIdsInsteadOfResolvingArbitraryResources() {
        assertTrue(FlowTemplateCatalog.find("../secrets").isEmpty());
        assertThrows(IllegalArgumentException.class,
                () -> FlowTemplateCatalog.readDocument("../secrets"));
    }

    @Test
    void patrolTemplateContainsARealRepeatLoop() throws IOException {
        Workflow patrol = FlowSerializer.deserialize(FlowTemplateCatalog.readDocument("patrol"));
        assertTrue(patrol.nodes().stream().anyMatch(node -> node.typeId().equals("FOR")));
        assertTrue(patrol.nodes().stream().anyMatch(node -> node.typeId().equals("LOOP_END")));
        assertEquals(7, patrol.nodes().size());
    }
}
