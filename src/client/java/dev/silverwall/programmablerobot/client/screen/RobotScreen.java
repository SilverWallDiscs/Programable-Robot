package dev.silverwall.programmablerobot.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.menu.RobotMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;

/** Compact robot control and inventory screen. */
public final class RobotScreen extends AbstractContainerScreen<RobotMenu> {
    private static final int SCREEN_WIDTH = 196;
    private static final int SCREEN_HEIGHT = 276;

    private static final int BACKGROUND = 0xFFBEC6CC;
    private static final int HEADER = 0xFF252D36;
    private static final int ROBOT_PANEL = 0xFF283C48;
    private static final int PLAYER_PANEL = 0xFF56616B;
    private static final int ACCENT = 0xFF36C5D0;

    private static final int PICK_UP_X = 136;
    private static final int PICK_UP_Y = 29;
    private static final int PICK_UP_WIDTH = 50;
    private static final int PICK_UP_HEIGHT = 18;
    private static final int RUN_X = 136;
    private static final int RUN_Y = 50;
    private static final int RUN_WIDTH = 50;
    private static final int RUN_HEIGHT = 18;

    public RobotScreen(RobotMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, SCREEN_WIDTH, menu.isRemoteControl() ? 154 : SCREEN_HEIGHT);
        titleLabelX = 12;
        titleLabelY = 10;
        inventoryLabelX = 12;
        inventoryLabelY = menu.isRemoteControl() ? 126 : 180;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        int x = leftPos;
        int y = topPos;

        if (menu.isRemoteControl()) {
            graphics.fill(x, y, x + imageWidth, y + imageHeight, 0xFF0A121A);
            graphics.fill(x + 2, y + 2, x + imageWidth - 2, y + imageHeight - 2, 0xFF233C49);
            drawPanel(graphics, x + 5, y + 5, 186, 36, 0xFF13242D, 0xFF0D1A22);
            drawPanel(graphics, x + 8, y + 44, 180, 66, 0xFF4E8B96, 0xFF142B36);
            drawSlotGrid(graphics, x + 17, y + 50, 9, 3, 0xFF5BABB4, 0xFF1B303A);
            drawButton(graphics, x + 57, y + 116, 82, 20, 0xFFD8E7E9);
            return;
        }

        graphics.fill(x, y, x + imageWidth, y + imageHeight, 0xFF11161C);
        graphics.fill(x + 2, y + 2, x + imageWidth - 2, y + imageHeight - 2, BACKGROUND);

        drawPanel(graphics, x + 5, y + 5, 186, 18, 0xFF141B22, HEADER);
        drawPanel(graphics, x + 8, y + 27, 62, 62, 0xFF65727B, 0xFF080C10);
        drawPanel(graphics, x + 73, y + 27, 115, 88, 0xFF82919A, HEADER);

        drawPanel(graphics, x + 8, y + 122, 180, 62, 0xFF71909A, ROBOT_PANEL);
        drawPanel(graphics, x + 8, y + 188, 180, 84, 0xFF8F9BA3, PLAYER_PANEL);

        // Leave a one-pixel frame around every slot so both inventories read as grids.
        drawSlotGrid(graphics, x + 17, y + 126, 9, 3, 0xFF5BABB4, 0xFF1B303A);
        drawSlotGrid(graphics, x + 17, y + 194, 9, 3, 0xFF27323B, 0xFF35414B);
        drawSlotGrid(graphics, x + 17, y + 252, 9, 1, 0xFF27323B, 0xFF35414B);
        drawSlotGrid(graphics, x + 78, y + 78, 1, 1, 0xFF5BABB4, 0xFF1B303A);
        drawSlotGrid(graphics, x + 127, y + 78, 3, 2, 0xFF5BABB4, 0xFF1B303A);

        drawButton(graphics, x + PICK_UP_X, y + PICK_UP_Y,
                PICK_UP_WIDTH, PICK_UP_HEIGHT, 0xFFE1E5E8);
        drawButton(graphics, x + RUN_X, y + RUN_Y,
                RUN_WIDTH, RUN_HEIGHT, 0xFFD3DADE);

        Entity entity = Minecraft.getInstance().level == null
                ? null : Minecraft.getInstance().level.getEntity(menu.getRobotEntityId());
        if (entity instanceof RobotEntity robot) {
            EntityPortraitWidget.extractEntityInInventoryFollowsMouse(
                    graphics, x + 11, y + 30, x + 67, y + 86, 28.0F, 0.0F, robot
            );
        }
    }

    private static void drawPanel(GuiGraphicsExtractor graphics, int x, int y,
                                  int width, int height, int border, int fill) {
        graphics.fill(x, y, x + width, y + height, border);
        graphics.fill(x + 2, y + 2, x + width - 2, y + height - 2, fill);
    }

    private static void drawSlotGrid(GuiGraphicsExtractor graphics, int x, int y,
                                     int columns, int rows, int border, int slotFill) {
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                int slotX = x + column * 18;
                int slotY = y + row * 18;
                graphics.fill(slotX - 1, slotY - 1, slotX + 17, slotY + 17, border);
                graphics.fill(slotX, slotY, slotX + 16, slotY + 16, slotFill);
                graphics.fill(slotX, slotY, slotX + 16, slotY + 1, 0x40FFFFFF);
                graphics.fill(slotX, slotY, slotX + 1, slotY + 16, 0x40FFFFFF);
            }
        }
    }

    private static void drawButton(GuiGraphicsExtractor graphics, int x, int y,
                                   int width, int height, int color) {
        graphics.fill(x, y, x + width, y + height, 0xFF171B20);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFF68727A);
        graphics.fill(x + 2, y + 2, x + width - 2, y + height - 2, color);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics) {
        if (menu.isRemoteControl()) {
            graphics.text(font, "NEURAL LINK  /  REMOTE INVENTORY", 12, 10, 0xFFE8F2F5, false);
            graphics.text(font, "ROBOT BATTERY " + menu.getRobotBatteryLevel() + "%",
                    14, 31, 0xFF7DE2DE, false);
            graphics.text(font, "DISCONNECT", 74, 123, 0xFF15191E, false);
            return;
        }
        graphics.text(font, "ROBOT CONTROL", 12, 10, 0xFFE8F2F5, false);
        graphics.text(font, "EQUIPPED", 78, 68, 0xFFCAD4DA, false);
        graphics.text(font, "UPGRADES", 127, 68, 0xFFCAD4DA, false);

        graphics.text(font, menu.isRobotRunning() ? "RUNNING" : "IDLE",
                78, 31, menu.isRobotRunning() ? ACCENT : 0xFFE0E7EB, false);
        graphics.text(font, "BAT " + menu.getRobotBatteryLevel() + "%",
                78, 44, 0xFFE0E7EB, false);
        graphics.fill(78, 58, 128, 63, 0xFF64717B);
        int batteryWidth = 50 * menu.getRobotBatteryLevel() / 100;
        if (batteryWidth > 0) {
            graphics.fill(78, 58, 78 + batteryWidth, 63, ACCENT);
        }

        graphics.text(font, "PICK UP", PICK_UP_X + 4, PICK_UP_Y + 6, 0xFF15191E, false);
        String runLabel = menu.isRobotRunning() ? "STOP" : "RUN";
        int runLabelX = menu.isRobotRunning() ? 149 : 152;
        graphics.text(font, runLabel, runLabelX, RUN_Y + 6, 0xFF15191E, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.buttonInfo().button() == InputConstants.MOUSE_BUTTON_LEFT) {
            double mouseX = event.x() - leftPos;
            double mouseY = event.y() - topPos;

            if (menu.isRemoteControl() && inside(mouseX, mouseY, 57, 116, 82, 20)) {
                Minecraft.getInstance().gameMode.handleInventoryButtonClick(
                        menu.containerId, RobotMenu.REMOTE_DISCONNECT_BUTTON
                );
                return true;
            }

            if (inside(mouseX, mouseY, PICK_UP_X, PICK_UP_Y, PICK_UP_WIDTH, PICK_UP_HEIGHT)) {
                Minecraft.getInstance().gameMode.handleInventoryButtonClick(
                        menu.containerId, RobotMenu.PICK_UP_BUTTON
                );
                return true;
            }
            if (inside(mouseX, mouseY, RUN_X, RUN_Y, RUN_WIDTH, RUN_HEIGHT)) {
                Minecraft.getInstance().gameMode.handleInventoryButtonClick(
                        menu.containerId, RobotMenu.TOGGLE_RUN_BUTTON
                );
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private static boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
