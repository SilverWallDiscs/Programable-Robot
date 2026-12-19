package dev.silverwall.programmablerobot.flow.model;

import dev.silverwall.programmablerobot.flow.serialization.FlowCompression;
import dev.silverwall.programmablerobot.flow.serialization.FlowSerializer;
import dev.silverwall.programmablerobot.flow.serialization.FlowV1Migrator;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FlowModelTest {
    @Test
    void v2RoundTripPreservesDocumentData() {
        Workflow workflow = new Workflow("wf-main", "Robot patrol");
        workflow.addNode(new Node("start", "START", 40, 60,
                List.of(Port.flowOutput("next", "Next")), Map.of("value", "begin")));
        workflow.addNode(new Node("branch", "IF", 220, 60,
                List.of(Port.flowInput("in", "In", true), Port.flowOutput("true", "True"),
                        Port.flowOutput("false", "False"),
                        Port.dataInput("condition", "Condition", FlowDataType.BOOL, true),
                        Port.dataOutput("result", "Result", FlowDataType.BOOL)),
                Map.of("expression", "inventory_full")));
        workflow.addNode(new Node("say", "SAY", 460, 80,
                List.of(Port.flowInput("in", "In", true), Port.flowOutput("next", "Next"),
                        Port.dataInput("message", "Message", FlowDataType.STRING, true)), Map.of("message", "hello")));
        workflow.addConnection(new Connection("start", "next", "branch", "in"));
        workflow.addConnection(new Connection("branch", "true", "say", "in"));
        workflow.addVariable(new Variable("var-battery", "battery", FlowDataType.NUMBER, "100"));
        workflow.addVariable(new Variable("var-position", "home", FlowDataType.POS, "0,64,0"));
        workflow.addComment(new Comment("note-1", 80, 240, 220, 110, "Remember to recharge", 0xFF34495E));
        workflow.addFrame(new Frame("frame-1", "Startup", 20, 20, 600, 300, 0xFF1C3B50,
                List.of("start", "branch")));

        Workflow decoded = FlowSerializer.deserialize(FlowSerializer.serialize(workflow));
        assertEquals(workflow.id(), decoded.id());
        assertEquals(workflow.name(), decoded.name());
        assertEquals(workflow.nodes().size(), decoded.nodes().size());
        assertEquals(workflow.connections(), decoded.connections());
        assertEquals(workflow.variables(), decoded.variables());
        assertEquals(workflow.comments(), decoded.comments());
        assertEquals(workflow.frames(), decoded.frames());
        assertEquals(List.of("start", "branch"), decoded.frames().get(0).nodeIds());
        Node branch = decoded.findNode("branch");
        assertEquals(5, branch.ports().size());
        assertEquals("inventory_full", branch.parameter("expression", ""));
        assertTrue(Port.canConnect(branch.findPort("result"),
                new Port("text", "Text", PortDirection.INPUT, FlowDataType.STRING, false, false)));
    }

    @Test
    void largeWorkflowUsesGzipStorageAndLoadsBack() {
        Workflow workflow = new Workflow("large", "Large workflow");
        for (int i = 0; i < 300; i++) {
            workflow.addNode(new Node("n-" + i, "SAY", i * 10, i * 4,
                    List.of(Port.flowInput("in", "In", true), Port.flowOutput("next", "Next")),
                    Map.of("value", "Repeated workflow parameter text ".repeat(8) + i)));
        }
        String stored = FlowSerializer.serializeForStorage(workflow);
        assertTrue(stored.startsWith(FlowSerializer.V2_HEADER + "\nGZIP|"));
        Workflow loaded = FlowSerializer.deserialize(stored);
        assertEquals(300, loaded.nodes().size());
        assertEquals(workflow.findNode("n-299").parameter("value", ""),
                loaded.findNode("n-299").parameter("value", ""));
    }

    @Test
    void decompressionRejectsExpandedPayloadAboveLimit() {
        String compressed = FlowCompression.compress("x".repeat(20_000));
        assertThrows(IllegalArgumentException.class, () -> FlowCompression.decompress(compressed, 1024));
    }

    @Test
    void migrationPreservesAllSevenLegacyTypesAndConnections() {
        String[] types = {"START", "MOVE", "WAIT", "BREAK", "LOOK", "USE", "SAY"};
        String[] values = {"Program starts", "forward", "1.5", "", "north", "", "All done"};
        StringBuilder old = new StringBuilder("ROBOS_FLOW|1\n");
        for (int i = 0; i < types.length; i++) {
            String value = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(values[i].getBytes(StandardCharsets.UTF_8));
            String next = i + 1 < types.length ? "node-" + (i + 2) : "";
            old.append("NODE|node-").append(i + 1).append('|').append(types[i]).append('|')
                    .append(20 + i * 30).append('|').append(40 + i * 20).append('|').append(value).append('|')
                    .append(next).append('\n');
        }
        Workflow migrated = FlowV1Migrator.migrate(old.toString());
        assertEquals(7, migrated.nodes().size());
        assertEquals(6, migrated.connections().size());
        assertEquals("MOVE", migrated.findNode("node-2").typeId());
        assertEquals("forward", migrated.findNode("node-2").parameter("value", ""));
        assertEquals(50, migrated.findNode("node-2").x());
        assertEquals("north", migrated.findNode("node-5").parameter("value", ""));
        assertEquals("All done", migrated.findNode("node-7").parameter("value", ""));
        assertEquals(new Connection("node-1", "next", "node-2", "in"), migrated.connections().get(0));
        String migratedText = FlowSerializer.serializeForStorage(migrated);
        assertTrue(migratedText.startsWith(FlowSerializer.V2_HEADER));
        assertEquals(7, FlowSerializer.deserialize(migratedText).nodes().size());
    }

    @Test
    void migrationAcceptsWindowsLineEndingsAndDoesNotReserveMalformedNodeIds() {
        String value = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("hello".getBytes(StandardCharsets.UTF_8));
        String old = "ROBOS_FLOW|1\r\n"
                + "NODE|node-2|MOVE|bad-x|0||\r\n"
                + "NODE|node-1|START|10|20||node-2\r\n"
                + "NODE|node-2|SAY|30|40|" + value + "|\r\n";

        Workflow migrated = FlowSerializer.deserialize(old);
        assertEquals(2, migrated.nodes().size());
        assertEquals("SAY", migrated.findNode("node-2").typeId());
        assertEquals("hello", migrated.findNode("node-2").parameter("value", ""));
        assertEquals(1, migrated.connections().size());
    }

    @Test
    void serializerRejectsIncompatiblePortTypes() {
        Workflow workflow = new Workflow("bad", "Bad connection");
        workflow.addNode(new Node("source", "NUMBER", 0, 0,
                List.of(Port.dataOutput("value", "Value", FlowDataType.NUMBER)), Map.of()));
        workflow.addNode(new Node("target", "POSITION", 0, 0,
                List.of(Port.dataInput("position", "Position", FlowDataType.POS, true)), Map.of()));
        workflow.addConnection(new Connection("source", "value", "target", "position"));
        assertThrows(IllegalArgumentException.class, () -> FlowSerializer.serialize(workflow));
    }

    @Test
    void removingNodeAlsoRemovesFrameMembership() {
        Workflow workflow = new Workflow("frames", "Frames");
        workflow.addNode(new Node("kept", "SAY", 0, 0));
        workflow.addNode(new Node("removed", "SAY", 0, 0));
        workflow.addFrame(new Frame("frame", "Group", 0, 0, 100, 100, 0xFF123456,
                List.of("kept", "removed")));
        workflow.removeNode("removed");
        assertEquals(List.of("kept"), workflow.frames().get(0).nodeIds());
    }

    @Test
    void serializerRejectsFramesWithMissingNodes() {
        Workflow workflow = new Workflow("frames", "Invalid frame");
        workflow.addFrame(new Frame("frame", "Missing member", 0, 0, 100, 100, 0xFF123456,
                List.of("missing-node")));
        assertThrows(IllegalArgumentException.class, () -> FlowSerializer.serialize(workflow));
    }

    @Test
    void migrationInsertsStartWhenLegacyFileDoesNotContainOne() {
        String value = Base64.getUrlEncoder().withoutPadding().encodeToString("east".getBytes(StandardCharsets.UTF_8));
        Workflow migrated = FlowV1Migrator.migrate("ROBOS_FLOW|1\nNODE|node-2|MOVE|100|120|" + value + "|\n");
        assertEquals(2, migrated.nodes().size());
        assertEquals("START", migrated.nodes().get(0).typeId());
        assertEquals("node-2", migrated.nodes().get(1).id());
    }

    @Test
    void typeConversionsAreExplicitAndConservative() {
        assertTrue(FlowDataType.STRING.accepts(FlowDataType.NUMBER));
        assertTrue(FlowDataType.STRING.accepts(FlowDataType.ITEM_ID));
        assertTrue(FlowDataType.ANY.accepts(FlowDataType.DICT));
        assertFalse(FlowDataType.NUMBER.accepts(FlowDataType.STRING));
        assertFalse(FlowDataType.POS.accepts(FlowDataType.LIST));
        assertFalse(Port.canConnect(Port.flowOutput("out", "Out"),
                Port.dataInput("in", "In", FlowDataType.ANY, false)));
    }
}
