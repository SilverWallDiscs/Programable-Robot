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
        graphics.text(font, FlowCanvas.shorten(font, window.filePath, window.width - 405),
                x + 390, y + 36, RobOSTheme.CYAN, false);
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

    private static void drawButton(GuiGraphicsExtractor graphics, Font font, int x, int y,
                                   int width, String label, int accent) {
        graphics.fill(x, y, x + width, y + 18, 0xFF15344A);
        graphics.fill(x, y, x + width, y + 1, accent);
        graphics.fill(x, y + 17, x + width, y + 18, RobOSTheme.BORDER);
        graphics.text(font, label, x + (width - font.width(label)) / 2, y + 5, RobOSTheme.TEXT, false);
    }
}
