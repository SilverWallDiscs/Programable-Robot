package dev.silverwall.programmablerobot.client.screen;

import dev.silverwall.programmablerobot.menu.StasisContainerMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Shows the targeted container and robot storage without the player's body inventory. */
public final class StasisContainerScreen extends AbstractContainerScreen<StasisContainerMenu> {
    private static final int WIDTH = 176;

    public StasisContainerScreen(StasisContainerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, WIDTH, menu.getPanelHeight());
        titleLabelX = 8;
        titleLabelY = 6;
        inventoryLabelX = 8;
        inventoryLabelY = menu.getRobotTop() - 14;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        int x = leftPos;
        int y = topPos;
        graphics.fill(x, y, x + imageWidth, y + imageHeight, 0xFF0B121A);
        graphics.fill(x + 2, y + 2, x + imageWidth - 2, y + imageHeight - 2, 0xFF1D2934);
        graphics.fill(x + 2, y + 2, x + imageWidth - 2, y + 18, 0xFF253B4A);
        graphics.fill(x + 2, y + 19, x + imageWidth - 2, y + 20, 0xFF38C9D2);

        drawGrid(graphics, x + 8, y + 18, 9, menu.getContainerRows(), 0xFF395867, 0xFF16242D);
        drawGrid(graphics, x + 8, y + menu.getRobotTop(), 9, 3, 0xFF28505C, 0xFF142832);
        graphics.fill(x + 8, y + menu.getRobotTop() - 18, x + imageWidth - 8,
                y + menu.getRobotTop() - 17, 0xFF38C9D2);
    }

    private static void drawGrid(GuiGraphicsExtractor graphics, int x, int y,
                                 int columns, int rows, int border, int slotFill) {
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                int sx = x + column * 18;
                int sy = y + row * 18;
                graphics.fill(sx - 1, sy - 1, sx + 17, sy + 17, border);
                graphics.fill(sx, sy, sx + 16, sy + 16, slotFill);
                graphics.fill(sx, sy, sx + 16, sy + 1, 0x40FFFFFF);
                graphics.fill(sx, sy, sx + 1, sy + 16, 0x40FFFFFF);
            }
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics) {
        graphics.text(font, "REMOTE STORAGE", 8, 6, 0xFFEAFBFF, false);
        graphics.text(font, "ROBOT INVENTORY", 8, menu.getRobotTop() - 14, 0xFF80DCE0, false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
