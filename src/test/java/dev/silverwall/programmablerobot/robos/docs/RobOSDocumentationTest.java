package dev.silverwall.programmablerobot.robos.docs;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeRegistry;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

final class RobOSDocumentationTest {
    @Test
    void bundledCatalogIsCompleteAndAllInternalReferencesResolve() {
        assertTrue(RobOSDocumentation.validate() >= 30);
        assertNotNull(RobOSDocumentation.find("quick-start"));
        assertNotNull(RobOSDocumentation.find("api-signatures"));
        assertNotNull(RobOSDocumentation.find("flow-nodes"));
        assertNotNull(RobOSDocumentation.find("fleet-guide"));
        assertNotNull(RobOSDocumentation.find("mcp-guide"));
        assertNotNull(RobOSDocumentation.find("troubleshooting"));
    }

    @Test
    void exportedRobotApiMethodsAreGeneratedIntoTheReference() {
        String reference = RobOSDocumentation.find("api-signatures").content();
        assertTrue(RobOSDocumentation.exportedApiMethods().size() >= 55);
        assertTrue(reference.contains("move(String)"));
        assertTrue(reference.contains("look(String, double)"));
        assertTrue(reference.contains("use(String)"));
        assertTrue(reference.contains("name(String)"));
        assertTrue(reference.contains("retryAction(String, String, int, int)"));
    }

    @Test
    void flowDocumentationContainsEveryRegisteredBuiltInNode() {
        String docs = RobOSDocumentation.find("flow-nodes").content();
        Set<String> missing = FlowNodeRegistry.builtIns().all().stream()
                .map(type -> type.id())
                .filter(id -> !docs.contains("### " + id + " — "))
                .collect(Collectors.toSet());
        assertTrue(missing.isEmpty(), "Undocumented Flow nodes: " + missing);
    }

    @Test
    void searchFindsFunctionsSubsystemsAndTutorials() {
        assertTrue(RobOSDocumentation.search("move_to").stream()
                .anyMatch(page -> page.id().equals("api-movement")));
        assertTrue(RobOSDocumentation.search("Security Lock").stream()
                .anyMatch(page -> page.id().equals("administration")));
        assertTrue(RobOSDocumentation.search("Stasis Pod").stream()
                .anyMatch(page -> page.id().equals("tutorial-09")));
    }

    @Test
    void searchNormalizesCasePunctuationUnderscoresAndAccents() {
        assertTrue(RobOSDocumentation.search("MOVE()").stream()
                .anyMatch(page -> page.id().equals("api-movement")));
        assertTrue(RobOSDocumentation.search("move_to").stream()
                .anyMatch(page -> page.id().equals("api-reference")));
        assertTrue(RobOSDocumentation.search("security-lock").stream()
                .anyMatch(page -> page.id().equals("administration")));
        assertEquals("programacion robot",
                RobOSDocumentation.normalizeSearchText("Programación ROBOT!"));
    }

    @Test
    void bundledDocumentationIsReadOnlyCatalogContent() {
        assertTrue(RobOSDocumentation.find("overview").summary().toLowerCase().contains("offline handbook"));
        assertTrue(RobOSDocumentation.find("overview").content().contains("read-only"));
    }
}
