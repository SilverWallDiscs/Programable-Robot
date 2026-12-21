package dev.silverwall.programmablerobot.client.robos;

import dev.silverwall.programmablerobot.flow.validation.FlowValidationResult;
import dev.silverwall.programmablerobot.flow.validation.FlowValidator;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Flow editor toolbar and high-level workflow operations. */
final class FlowEditorWidget {
    private FlowEditorWidget() { }

    static void drawToolbar(GuiGraphicsExtractor graphics, Font font, RobOSWindow window) {
        int x = window.x, y = window.y;
        drawButton(graphics, font, x + 10, y + 31, 48, "SAVE", RobOSTheme.CYAN_DIM);
        drawButton(graphics, font, x + 64, y + 31, 48, "RUN", RobOSTheme.GREEN);
        drawButton(graphics, font, x + 118, y + 31, 48, "STOP", RobOSTheme.AMBER);
        drawButton(graphics, font, x + 172, y + 31, 40, "UNDO", 0xFF46657D);
        drawButton(graphics, font, x + 216, y + 31, 40, "REDO", 0xFF46657D);
        drawButton(graphics, font, x + 260, y + 31, 56, "NODES",
                window.flowPaletteOpen ? RobOSTheme.CYAN : 0xFF31516A);
        drawButton(graphics, font, x + 320, y + 31, 62, "PREVIEW", 0xFF46657D);
        drawButton(graphics, font, x + 390, y + 31, 38, "FIT", RobOSTheme.CYAN_DIM);
        graphics.text(font, FlowCanvas.shorten(font, window.filePath, window.width - 450),
                x + 434, y + 36, RobOSTheme.CYAN, false);

        drawButton(graphics, font, x + 10, y + 53, 48, "PAUSE", 0xFFB7791F);
        drawButton(graphics, font, x + 64, y + 53, 58, "RESUME", RobOSTheme.GREEN);
        drawButton(graphics, font, x + 128, y + 53, 44, "STEP", 0xFF46657D);
        String debugState = window.flowTraceState == null ? "IDLE" : window.flowTraceState;
        graphics.text(font, "DEBUG " + debugState, x + 182, y + 58,
                debugState.equals("PAUSED") ? RobOSTheme.AMBER : RobOSTheme.MUTED, false);
    }

    static String generatePython(RobOSFlowGraph graph) {
        if (graph == null) throw new IllegalArgumentException("No workflow is open");
        return graph.generatePython();
    }

    static String exportPython(RobOSFlowGraph graph) {
        if (graph == null) throw new IllegalArgumentException("No workflow is open");
        return graph.exportPythonContent();
    }

    static FlowValidationResult validate(RobOSFlowGraph graph) {
        if (graph == null) throw new IllegalArgumentException("No workflow is open");
        return new FlowValidator().validate(graph.toWorkflow());
    }


    static void drawDebugPanel(GuiGraphicsExtractor graphics, Font font, RobOSWindow window) {
        int x = window.x + 12;
        int y = window.y + window.height - 78;
        int width = Math.max(80, window.width - 24);
        graphics.fill(x, y, x + width, y + 66, 0xFF0A1825);
        graphics.fill(x, y, x + width, y + 1, RobOSTheme.BORDER);
        String state = window.flowTraceState == null ? "IDLE" : window.flowTraceState;
        String node = window.activeFlowNodeId == null || window.activeFlowNodeId.isBlank()
                ? "—" : window.activeFlowNodeId;
        graphics.text(font, "DEBUG  " + state + "   NODE " + FlowCanvas.shorten(font, node, 150)
                        + "   LINE " + window.flowTraceLine,
                x + 8, y + 7, state.equals("PAUSED") ? RobOSTheme.AMBER : RobOSTheme.CYAN, false);

        String[] watchLines = window.flowWatchData == null ? new String[0] : window.flowWatchData.split("\\R");
        StringBuilder watch = new StringBuilder("WATCH  ");
        for (int i = 0; i < Math.min(3, watchLines.length); i++) {
            if (i > 0) watch.append("   ");
            String[] pair = watchLines[i].split("\\|", 2);
            watch.append(pair[0]).append("=").append(pair.length > 1 ? pair[1] : "");
        }
        graphics.text(font, FlowCanvas.shorten(font, watch.toString(), width - 16),
                x + 8, y + 25, RobOSTheme.TEXT, false);

        String[] historyLines = window.flowHistoryData == null ? new String[0] : window.flowHistoryData.split("\\R");
        StringBuilder history = new StringBuilder("HISTORY  ");
        for (int i = Math.max(0, historyLines.length - 3); i < historyLines.length; i++) {
            String[] parts = historyLines[i].split("\\|", 3);
            if (history.length() > 9) history.append("   ");
            if (parts.length == 3) history.append(parts[1]).append(":").append(parts[2]);
        }
        graphics.text(font, FlowCanvas.shorten(font, history.toString(), width - 16),
                x + 8, y + 43, RobOSTheme.MUTED, false);
    }

    private static void drawButton(GuiGraphicsExtractor graphics, Font font, int x, int y,
                                   int width, String label, int accent) {
        graphics.fill(x, y, x + width, y + 18, 0xFF15344A);
        graphics.fill(x, y, x + width, y + 1, accent);
        graphics.fill(x, y + 17, x + width, y + 18, RobOSTheme.BORDER);
        graphics.text(font, label, x + (width - font.width(label)) / 2, y + 5, RobOSTheme.TEXT, false);
    }
}
