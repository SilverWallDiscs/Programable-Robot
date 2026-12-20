package dev.silverwall.programmablerobot.client.robos;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Inspector panel rendering and typed-parameter hit-testing. */
final class FlowNodeInspector {
    private FlowNodeInspector() { }

    static FlowNodeType selectedType(RobOSWindow window) {
        if (window == null || window.flowGraph == null) return null;
        RobOSFlowGraph.Node selected = window.flowGraph.find(window.selectedFlowNodeId);
        return selected == null ? null : selected.definition();
    }

    static FlowParameterDefinition parameterAt(RobOSWindow window, int inspectorX, int inspectorY,
                                               double mouseX, double mouseY) {
        FlowNodeType type = selectedType(window);
        if (type == null) return null;
        int inspectorHeight = window.height - 88;
        RobOSFlowGraph.Node selected = window.flowGraph.find(window.selectedFlowNodeId);
        boolean showingFailure = selected != null && selected.id.equals(window.failedFlowNodeId)
                && "FAILED".equals(window.flowTraceState);
        boolean showingRunning = selected != null && selected.id.equals(window.activeFlowNodeId)
                && "RUNNING".equals(window.flowTraceState);
        int listOffset = showingFailure ? 190 : (showingRunning ? 106 : 78);
        int reservedHeight = showingFailure ? 278 : (showingRunning ? 200 : 172);
        int visibleRows = Math.max(1, Math.min(showingFailure ? 4 : 7,
                (inspectorHeight - reservedHeight) / 28));
        int row = (int) ((mouseY - inspectorY - listOffset) / 28.0D);
        if (mouseX < inspectorX + 6 || mouseX > inspectorX + 182
                || row < 0 || row >= visibleRows || row + window.flowInspectorScroll >= type.parameters().size()) {
            return null;
        }
        return type.parameters().get(row + window.flowInspectorScroll);
    }

    static void draw(GuiGraphicsExtractor graphics, Font font, RobOSWindow window,
                     int inspectorX, int inspectorY, int inspectorH) {
        graphics.fill(inspectorX, inspectorY, inspectorX + 188, inspectorY + inspectorH, 0xFF0D1E2C);
        graphics.fill(inspectorX, inspectorY, inspectorX + 188, inspectorY + 1, RobOSTheme.CYAN_DIM);
        drawButton(graphics, font, inspectorX + 6, inspectorY + 7, 86, "INSPECT", RobOSTheme.CYAN_DIM);
        drawButton(graphics, font, inspectorX + 96, inspectorY + 7, 86, "NODES", 0xFF1B3041);

        RobOSFlowGraph.Node selected = window.flowGraph.find(window.selectedFlowNodeId);
        if (selected == null) {
            graphics.text(font, "NO NODE SELECTED", inspectorX + 9, inspectorY + 43, RobOSTheme.MUTED, false);
            graphics.text(font, "Select a block to", inspectorX + 9, inspectorY + 67, RobOSTheme.TEXT, false);
            graphics.text(font, "inspect its settings.", inspectorX + 9, inspectorY + 81, RobOSTheme.TEXT, false);
            graphics.text(font, "Shift-click for multi-select.", inspectorX + 9,
                    inspectorY + 112, RobOSTheme.MUTED, false);
            graphics.text(font, "Right-click canvas for tools.", inspectorX + 9,
                    inspectorY + 126, RobOSTheme.MUTED, false);
            return;
        }

        FlowNodeType definition = selected.definition();
        graphics.text(font, FlowCanvas.shorten(font,
                        definition == null ? selected.type : definition.title().toUpperCase(java.util.Locale.ROOT), 170),
                inspectorX + 9, inspectorY + 39, FlowCanvas.accent(selected.type), false);
        String desc = definition == null ? "" : definition.summary();
        graphics.text(font, FlowCanvas.shorten(font, desc, 168),
                inspectorX + 9, inspectorY + 53, RobOSTheme.MUTED, false);
        if (definition != null && !definition.requiredUpgrades().isEmpty()) {
            graphics.text(font, FlowCanvas.shorten(font,
                            "REQUIRES " + String.join(", ", definition.requiredUpgrades()), 168),
                    inspectorX + 9, inspectorY + 66, RobOSTheme.AMBER, false);
        }

        boolean showingFailure = selected.id.equals(window.failedFlowNodeId)
                && "FAILED".equals(window.flowTraceState);
        boolean showingRunning = selected.id.equals(window.activeFlowNodeId)
                && "RUNNING".equals(window.flowTraceState);
        int listY;
        int visibleRows;
        if (showingFailure) {
            graphics.fill(inspectorX + 6, inspectorY + 76, inspectorX + 182, inspectorY + 181, 0xFF321C28);
            graphics.fill(inspectorX + 6, inspectorY + 76, inspectorX + 182, inspectorY + 78, RobOSTheme.RED);
            graphics.text(font, window.flowTraceLine > 0
                            ? "FAILED · LINE " + window.flowTraceLine : "VALIDATION FAILED",
                    inspectorX + 11, inspectorY + 84, RobOSTheme.RED, false);
            graphics.text(font, "CAUSE", inspectorX + 11, inspectorY + 99, RobOSTheme.MUTED, false);
            drawWrapped(graphics, font, window.flowTraceMessage,
                    inspectorX + 11, inspectorY + 111, 164, 2, RobOSTheme.TEXT);
            graphics.text(font, "SUGGESTION", inspectorX + 11, inspectorY + 139,
                    RobOSTheme.AMBER, false);
            drawWrapped(graphics, font, window.flowTraceSuggestion,
                    inspectorX + 11, inspectorY + 151, 164, 2, RobOSTheme.TEXT);
            listY = inspectorY + 190;
            visibleRows = Math.max(1, Math.min(4, (inspectorH - 278) / 28));
        } else {
            if (showingRunning) {
                graphics.fill(inspectorX + 6, inspectorY + 76, inspectorX + 182, inspectorY + 99, 0xFF132E49);
                graphics.fill(inspectorX + 6, inspectorY + 76, inspectorX + 182, inspectorY + 78, 0xFF4DA3FF);
                graphics.text(font, "RUNNING · LINE " + window.flowTraceLine,
                        inspectorX + 11, inspectorY + 84, 0xFF78BCFF, false);
            }
            listY = inspectorY + (showingRunning ? 106 : 78);
            visibleRows = Math.max(1, Math.min(7, (inspectorH - (showingRunning ? 200 : 172)) / 28));
        }
        int parameterCount = definition == null ? 0 : definition.parameters().size();
        window.flowInspectorScroll = Math.max(0, Math.min(window.flowInspectorScroll,
                Math.max(0, parameterCount - visibleRows)));
        for (int row = 0; row < visibleRows && row + window.flowInspectorScroll < parameterCount; row++) {
            FlowParameterDefinition parameter = definition.parameters().get(row + window.flowInspectorScroll);
            int ry = listY + row * 28;
            String value = selected.parameter(parameter.id(), parameter.defaultValue());
            graphics.fill(inspectorX + 6, ry, inspectorX + 182, ry + 25, 0xFF142F44);
            graphics.text(font, FlowCanvas.shorten(font,
                            parameter.label().toUpperCase(java.util.Locale.ROOT), 164),
                    inspectorX + 11, ry + 3, RobOSTheme.MUTED, false);
            graphics.text(font, FlowCanvas.shorten(font, value.isBlank() ? "(empty)" : value, 164),
                    inspectorX + 11, ry + 14, RobOSTheme.TEXT, false);
        }
        int actionY = inspectorY + inspectorH - 31;
        drawButton(graphics, font, inspectorX + 7, actionY, 84, "DELETE", RobOSTheme.RED);
        drawButton(graphics, font, inspectorX + 98, actionY, 84, "DUPLICATE", 0xFF426C84);
    }

    private static void drawWrapped(GuiGraphicsExtractor graphics, Font font, String value,
                                    int x, int y, int maxWidth, int maxLines, int color) {
        if (value == null || value.isBlank()) return;
        StringBuilder line = new StringBuilder();
        int rendered = 0;
        for (String word : value.split("\\s+")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && font.width(candidate) > maxWidth) {
                graphics.text(font, FlowCanvas.shorten(font, line.toString(), maxWidth),
                        x, y + rendered * 11, color, false);
                rendered++;
                line.setLength(0);
                line.append(word);
                if (rendered >= maxLines) return;
            } else {
                line.setLength(0);
                line.append(candidate);
            }
        }
        if (!line.isEmpty() && rendered < maxLines) {
            graphics.text(font, FlowCanvas.shorten(font, line.toString(), maxWidth),
                    x, y + rendered * 11, color, false);
        }
    }

    private static void drawButton(GuiGraphicsExtractor graphics, Font font, int x, int y,
                                   int width, String label, int accent) {
        graphics.fill(x, y, x + width, y + 18, 0xFF15344A);
        graphics.fill(x, y, x + width, y + 1, accent);
        graphics.fill(x, y + 17, x + width, y + 18, RobOSTheme.BORDER);
        graphics.text(font, label, x + (width - font.width(label)) / 2, y + 5, RobOSTheme.TEXT, false);
    }
}
