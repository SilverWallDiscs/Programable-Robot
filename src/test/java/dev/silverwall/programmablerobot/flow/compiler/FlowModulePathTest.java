package dev.silverwall.programmablerobot.flow.compiler;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FlowModulePathTest {
    @Test
    void acceptsOnlyRelativeModulesRflowPaths() {
        assertEquals("modules/shared/repair.rflow",
                FlowModulePath.normalize("modules/shared/repair.rflow"));
    }

    @Test
    void rejectsTraversalAndNonModulePaths() {
        assertThrows(IllegalArgumentException.class, () -> FlowModulePath.normalize("modules/../secret.rflow"));
        assertThrows(IllegalArgumentException.class, () -> FlowModulePath.normalize("modules/./secret.rflow"));
        assertThrows(IllegalArgumentException.class, () -> FlowModulePath.normalize("main.rflow"));
        assertThrows(IllegalArgumentException.class, () -> FlowModulePath.normalize("modules/secret.py"));
        assertThrows(IllegalArgumentException.class, () -> FlowModulePath.normalize("/modules/secret.rflow"));
        assertThrows(IllegalArgumentException.class, () -> FlowModulePath.normalize("modules\\\\secret.rflow"));
        assertThrows(IllegalArgumentException.class, () -> FlowModulePath.normalize("modules//secret.rflow"));
    }
}
