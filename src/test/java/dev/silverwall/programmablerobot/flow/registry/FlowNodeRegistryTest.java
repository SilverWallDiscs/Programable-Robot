package dev.silverwall.programmablerobot.flow.registry;

import dev.silverwall.programmablerobot.flow.docs.FlowNodeDocumentation;
import dev.silverwall.programmablerobot.flow.model.Port;
import dev.silverwall.programmablerobot.flow.registry.builtin.BuiltInFlowNodes;
import dev.silverwall.programmablerobot.upgrade.RobotUpgrade;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class FlowNodeRegistryTest {
    @Test
    void builtInRegistryContainsEveryLegacyNodeOnce() {
        FlowNodeRegistry registry = FlowNodeRegistry.builtIns();
        assertEquals(63, registry.size());
        assertEquals(Set.of("START", "MOVE", "WAIT", "BREAK", "LOOK", "USE", "SAY",
                        "IF", "IF_MERGE", "FOR", "WHILE", "LOOP_END", "TRY", "TRY_MERGE", "SET",
                        "WALK_FORCE", "UP", "DOWN", "JUMP", "JETPACK", "MOVE_TO",
                        "HIT", "PLACE_BLOCK", "FIX_POSITION", "HARVEST", "PLANT", "HOME", "EQUIP",
                        "DROP", "USE_ITEM", "TRANSFER", "WANDER", "STOP_WANDER", "SIT", "DANCE",
                        "LOOKING", "DETECT", "INSPECT", "CAN_MOVE", "SCAN_ENTITIES", "SCAN_BLOCKS",
                        "BATTERY", "IS_CHARGING", "COORDS", "INVENTORY", "COUNT_ITEM", "HAS_ITEM",
                        "HAS_ITEMS", "SURROUND", "RENAME", "LOG", "WGET", "PASTEBIN", "SUBWORKFLOW",
                        "CRAFT", "RETRY_ACTION", "RECOVER", "GPS_MARK", "GPS_GET", "ROUTE_BEGIN",
                        "ROUTE_ADD", "ROUTE_FOLLOW", "ROUTE_CLEAR"),
                Set.copyOf(registry.ids()));
        assertEquals("legacy.move", registry.require("MOVE").compilerKey());
        assertEquals("module.call", registry.require("SUBWORKFLOW").compilerKey());
        assertEquals(FlowNodeCategory.FLOW, registry.require("SUBWORKFLOW").category());
        assertEquals(FlowNodeCategory.TRIGGER, registry.require("START").category());
        assertEquals("next", registry.require("START").ports().get(0).id());
    }

    @Test
    void controlFlowNodesExposeStableCompilerKeys() {
        FlowNodeRegistry registry = FlowNodeRegistry.builtIns();
        assertEquals("control.if", registry.require("IF").compilerKey());
        assertEquals("control.for", registry.require("FOR").compilerKey());
        assertEquals("control.while", registry.require("WHILE").compilerKey());
        assertEquals("control.try", registry.require("TRY").compilerKey());
        assertEquals("control.loop_end", registry.require("LOOP_END").compilerKey());
    }

    @Test
    void robotApiNodesDeclareTypedResultsAndActualUpgradeRequirements() {
        FlowNodeRegistry registry = FlowNodeRegistry.builtIns();
        long apiNodes = registry.all().stream().filter(type -> type.compilerKey().startsWith("api.")).count();
        assertEquals(47, apiNodes);

        for (FlowNodeType type : registry.all()) {
            if (!type.compilerKey().startsWith("api.") || type.compilerKey().startsWith("api.void.")) continue;
            FlowParameterDefinition result = type.findParameter("result");
            assertNotNull(result, () -> type.id() + " should expose its return value");
            assertEquals(FlowParameterType.STRING, result.type());
            assertFalse(result.required(), () -> type.id() + " must allow a caller to ignore its return value");
        }

        assertEquals(Set.of("jetpack"), registry.require("JETPACK").requiredUpgrades());
        assertEquals(Set.of("jetpack"), registry.require("UP").requiredUpgrades());
        assertEquals(Set.of("jetpack"), registry.require("DOWN").requiredUpgrades());
        assertEquals(Set.of("farming_module"), registry.require("HARVEST").requiredUpgrades());
        assertEquals(Set.of("farming_module"), registry.require("PLANT").requiredUpgrades());
        assertEquals(Set.of("home_beacon"), registry.require("HOME").requiredUpgrades());
        assertTrue(registry.require("CRAFT").requiredUpgrades().isEmpty());
        assertTrue(registry.require("RETRY_ACTION").requiredUpgrades().isEmpty());
        assertEquals(Set.of("scanner"), registry.require("SCAN_BLOCKS").requiredUpgrades());
        assertEquals(Set.of("network_module"), registry.require("WGET").requiredUpgrades());
        assertEquals(Set.of("network_module"), registry.require("PASTEBIN").requiredUpgrades());
        assertTrue(registry.require("SCAN_ENTITIES").requiredUpgrades().isEmpty(),
                "The basic entity scan works without SCANNER; the upgrade only extends its range and result cap.");
    }

    @Test
    void typedParametersValidateTheirValuesAndLimits() {
        FlowNodeType move = FlowNodeRegistry.builtIns().require("MOVE");
        FlowParameterDefinition direction = move.findParameter("value");
        assertNotNull(direction);
        assertTrue(direction.isValid("forward"));
        assertTrue(direction.isValid("west"));
        assertFalse(direction.isValid("up"));
        assertTrue(direction.validationError("up").orElseThrow().contains("expected one of"));

        FlowParameterDefinition wait = FlowNodeRegistry.builtIns().require("WAIT").findParameter("value");
        assertTrue(wait.isValid("1.25"));
        assertTrue(wait.isValid("0"));
        assertFalse(wait.isValid("-0.1"));
        assertFalse(wait.isValid("31"));
        assertFalse(wait.isValid("NaN"));

        FlowNodeType retry = FlowNodeRegistry.builtIns().require("RETRY_ACTION");
        assertTrue(retry.findParameter("attempts").isValid("5"));
        assertFalse(retry.findParameter("attempts").isValid("6"));
        assertTrue(retry.findParameter("timeout").isValid("60"));
        assertFalse(retry.findParameter("timeout").isValid("61"));
        assertTrue(FlowNodeRegistry.builtIns().require("MOVE_TO").findParameter("timeout").isValid("30"));

        FlowParameterDefinition message = FlowNodeRegistry.builtIns().require("SAY").findParameter("value");
        assertTrue(message.isValid("hello"));
        assertFalse(message.isValid("  "));

        // V1 migration stores all legacy node values under "value".
        for (String nodeId : List.of("MOVE", "WAIT", "LOOK", "SAY")) {
            assertNotNull(FlowNodeRegistry.builtIns().require(nodeId).findParameter("value"));
        }
    }

    @Test
    void registryRejectsDuplicateIdsWithoutReplacingExistingDefinitions() {
        FlowNodeRegistry registry = FlowNodeRegistry.empty();
        BuiltInFlowNodes.registerAll(registry);
        FlowNodeType original = registry.require("MOVE");
        assertThrows(IllegalArgumentException.class, () -> registry.register(original));
        assertSame(original, registry.require("MOVE"));
    }

    @Test
    void oneAdditionalDefinitionCanBeRegisteredWithoutChangingTheRegistry() {
        FlowNodeRegistry registry = FlowNodeRegistry.empty();
        registry.register(() -> new FlowNodeType("TEST_EXTENSION", FlowNodeCategory.DATA,
                "Test extension", "box", "Test summary", "Test tooltip",
                List.of(Port.dataOutput("value", "Value", dev.silverwall.programmablerobot.flow.model.FlowDataType.STRING)),
                List.of(FlowParameterDefinition.string("text", "Text", true, "test", "Test text.")),
                Set.of("long_arm"), "test.extension"));
        assertEquals("test.extension", registry.require("TEST_EXTENSION").compilerKey());
        assertEquals(Set.of("long_arm"), registry.require("TEST_EXTENSION").requiredUpgrades());
    }

    @Test
    void upgradeRequirementsUseRealRobotUpgradeIds() {
        Set<String> available = java.util.Arrays.stream(RobotUpgrade.values())
                .map(RobotUpgrade::id).collect(java.util.stream.Collectors.toSet());
        for (FlowNodeType type : FlowNodeRegistry.builtIns().all()) {
            assertTrue(available.containsAll(type.requiredUpgrades()),
                    () -> type.id() + " declares an unknown upgrade id");
        }
        assertTrue(available.contains("long_arm"));
        assertTrue(available.contains("scanner"));
        assertTrue(available.contains("farming_module"));
        assertTrue(available.contains("home_beacon"));
        assertTrue(available.contains("network_module"));
        assertTrue(available.contains("jetpack"));
    }

    @Test
    void generatedNodeDocumentationMatchesTheCommittedFile() throws Exception {
        String generated = FlowNodeDocumentation.renderMarkdown(FlowNodeRegistry.builtIns());
        assertEquals(generated, Files.readString(Path.of("docs/flow/nodes.md"), StandardCharsets.UTF_8));
    }
}
