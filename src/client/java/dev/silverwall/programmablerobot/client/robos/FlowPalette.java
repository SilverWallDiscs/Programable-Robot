package dev.silverwall.programmablerobot.client.robos;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;
import java.util.Locale;

/** Palette panel rendering, category tabs and searchable registry filtering. */
final class FlowPalette {
    private FlowPalette() { }

    static List<FlowNodeType> visibleTypes(RobOSWindow window) {
        if (window == null || window.flowGraph == null) return List.of();
        String query = window.flowPaletteSearch == null ? ""
                : window.flowPaletteSearch.strip().toLowerCase(Locale.ROOT);
        return window.flowGraph.nodeTypes(window.flowPaletteCategory).stream()
                .filter(type -> query.isEmpty()
                        || type.id().toLowerCase(Locale.ROOT).contains(query)
                        || type.title().toLowerCase(Locale.ROOT).contains(query)
                        || type.summary().toLowerCase(Locale.ROOT).contains(query)
                        || type.tooltip().toLowerCase(Locale.ROOT).contains(query))
                .toList();
    }

    static FlowNodeCategory categoryAt(double mouseX, int panelX) {
        int tabWidth = 24;
        int tab = Math.max(0, Math.min(FlowNodeCategory.values().length - 1,
                (int) ((mouseX - panelX - 6) / tabWidth)));
        return FlowNodeCategory.values()[tab];
    }

    static void draw(GuiGraphicsExtractor graphics, Font font, RobOSWindow window,
                     int inspectorX, int inspectorY, int inspectorH) {
        drawPanel(graphics, inspectorX, inspectorY, inspectorH);
        drawButton(graphics, font, inspectorX + 6, inspectorY + 7, 86, "INSPECT", 0xFF1B3041);
        drawButton(graphics, font, inspectorX + 96, inspectorY + 7, 86, "NODES", RobOSTheme.CYAN_DIM);
        drawButton(graphics, font, inspectorX + 6, inspectorY + 31, 176,
                "SEARCH: " + (window.flowPaletteSearch.isBlank()
                        ? "ALL NODES" : shorten(font, window.flowPaletteSearch, 120)),
                0xFF29485F);

        FlowNodeCategory[] categories = FlowNodeCategory.values();
        String[] codes = {"T", "M", "A", "S", "F", "D", "Y"};
        for (int i = 0; i < categories.length; i++) {
            int tx = inspectorX + 6 + i * 24;
            graphics.fill(tx, inspectorY + 55, tx + 22, inspectorY + 75,
                    window.flowPaletteCategory == categories[i] ? RobOSTheme.PANEL_HOVER : 0xFF152B3D);
            graphics.text(font, codes[i], tx + 8, inspectorY + 62,
                    window.flowPaletteCategory == categories[i] ? RobOSTheme.CYAN : RobOSTheme.MUTED, false);
        }

        List<FlowNodeType> types = visibleTypes(window);
        int listY = inspectorY + 80;
        int visibleRows = Math.max(1, (inspectorH - 96) / 30);
        window.flowPaletteScroll = Math.max(0, Math.min(window.flowPaletteScroll,
                Math.max(0, types.size() - visibleRows)));
        for (int row = 0; row < visibleRows && row + window.flowPaletteScroll < types.size(); row++) {
            FlowNodeType type = types.get(row + window.flowPaletteScroll);
            int ry = listY + row * 30;
            graphics.fill(inspectorX + 6, ry, inspectorX + 182, ry + 27, 0xFF142F44);
            graphics.fill(inspectorX + 6, ry, inspectorX + 8, ry + 27, FlowCanvas.accent(type.id()));
            graphics.text(font, shorten(font, type.title(), 158), inspectorX + 12, ry + 4,
                    RobOSTheme.TEXT, false);
            graphics.text(font, shorten(font, type.summary(), 158), inspectorX + 12, ry + 16,
                    RobOSTheme.MUTED, false);
        }
        graphics.text(font, window.flowPaletteCategory.displayName().toUpperCase(Locale.ROOT)
                        + " · " + types.size() + " NODES",
                inspectorX + 8, inspectorY + inspectorH - 14, RobOSTheme.CYAN, false);
    }

    private static void drawPanel(GuiGraphicsExtractor graphics, int x, int y, int height) {
        graphics.fill(x, y, x + 188, y + height, 0xFF0D1E2C);
        graphics.fill(x, y, x + 188, y + 1, RobOSTheme.CYAN_DIM);
    }

    private static void drawButton(GuiGraphicsExtractor graphics, Font font, int x, int y,
                                   int width, String label, int accent) {
        graphics.fill(x, y, x + width, y + 18, 0xFF15344A);
        graphics.fill(x, y, x + width, y + 1, accent);
        graphics.fill(x, y + 17, x + width, y + 18, RobOSTheme.BORDER);
        graphics.text(font, label, x + (width - font.width(label)) / 2, y + 5, RobOSTheme.TEXT, false);
    }

    private static String shorten(Font font, String value, int maxWidth) {
        return FlowCanvas.shorten(font, value, maxWidth);
    }
}
