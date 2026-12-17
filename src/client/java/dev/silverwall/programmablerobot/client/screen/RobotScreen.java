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

/** Inventory and equipment interface matching the supplied robot UI reference. */
public final class RobotScreen extends AbstractContainerScreen<RobotMenu> {
    private static final int BACKGROUND = 0xFFBEC3C9;
    private static final int PANEL = 0xFF252C35;
    private static final int ACCENT = 0xFF36C5D0;

    private static final int PICK_UP_X = 276;
    private static final int PICK_UP_Y = 111;
    private static final int PICK_UP_WIDTH = 80;
    private static final int PICK_UP_HEIGHT = 22;
    private static final int RUN_X = 276;
    private static final int RUN_Y = 140;
    private static final int RUN_WIDTH = 80;
    private static final int RUN_HEIGHT = 22;

    public RobotScreen(RobotMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 372;
        imageHeight = 354;
        titleLabelX = 12;
        titleLabelY = 10;
        inventoryLabelX = 12;
        inventoryLabelY = 255;
    }

    @Override
    protected void extractBackground(GuiGraphicsExtractor graphics) {
        int x = leftPos;
        int y = topPos;

        graphics.fill(x, y, x + imageWidth, y + imageHeight, 0xFF11161C);
        graphics.fill(x + 2, y + 2, x + imageWidth - 2, y + imageHeight - 2, BACKGROUND);
        graphics.fill(x + 5, y + 5, x + imageWidth - 5, y + 25, PANEL);
        graphics.fill(x + 10, y + 30, x + 136, y + 166, PANEL);
        graphics.fill(x + 14, y + 34, x + 132, y + 162, 0xFF080C10);

        graphics.fill(x + 210, y + 30, x + 360, y + 90, 0xFF9DA4AC);
        graphics.fill(x + 214, y + 34, x + 356, y + 86, PANEL);
        graphics.fill(x + 138, y + 112, x + 164, y + 158, 0xFF9DA4AC);
        graphics.fill(x + 140, y + 114, x + 162, y + 156, PANEL);

        graphics.fill(x + 8, y + 176, x + 174, y + 246, 0xFF9DA4AC);
        graphics.fill(x + 10, y + 178, x + 172, y + 244, PANEL);
        graphics.fill(x + 8, y + 260, x + 174, y + 346, 0xFF9DA4AC);
        graphics.fill(x + 10, y + 262, x + 172, y + 344, PANEL);

        drawButton(graphics, x + PICK_UP_X, y + PICK_UP_Y, PICK_UP_WIDTH, PICK_UP_HEIGHT, 0xFFE0E2E4);
        drawButton(graphics, x + RUN_X, y + RUN_Y, RUN_WIDTH, RUN_HEIGHT, 0xFFCFD4DA);

        Entity entity = Minecraft.getInstance().level == null
                ? null : Minecraft.getInstance().level.getEntity(menu.getRobotEntityId());
        if (entity instanceof RobotEntity robot) {
            EntityPortraitWidget.extractEntityInInventoryFollowsMouse(
                    graphics, x + 14, y + 34, x + 132, y + 162, 58.0F, 0.0F, robot
            );
        }
    }

    private static void drawButton(GuiGraphicsExtractor graphics, int x, int y,
                                   int width, int height, int color) {
        graphics.fill(x, y, x + width, y + height, 0xFF171B20);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFF646B73);
        graphics.fill(x + 2, y + 2, x + width - 2, y + height - 2, color);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics) {
        int x = leftPos;
        int y = topPos;

        graphics.text(font, "ROBOT CONTROL", x + 14, y + 11, 0xFFE8F2F5, false);
        graphics.text(font, "EQUIPPED", x + 138, y + 100, 0xFF303943, false);
        graphics.text(font, "UPGRADES", x + 216, y + 36, 0xFFCAD3DC, false);
        graphics.text(font, "ROBOT INVENTORY", x + 12, y + 169, 0xFF27313B, false);
        graphics.text(font, "PLAYER INVENTORY", x + 12, y + 253, 0xFF27313B, false);
        graphics.text(font, "PICK UP", x + PICK_UP_X + 21, y + PICK_UP_Y + 7, 0xFF15191E, false);
        graphics.text(font, "RUN / STOP", x + RUN_X + 12, y + RUN_Y + 7, 0xFF15191E, false);

        Entity entity = Minecraft.getInstance().level == null
                ? null : Minecraft.getInstance().level.getEntity(menu.getRobotEntityId());
        if (entity instanceof RobotEntity robot) {
            String status = robot.isRunning() ? "RUNNING" : "IDLE";
            graphics.text(font, status, x + 144, y + 42,
                    robot.isRunning() ? ACCENT : 0xFF38434D, false);
            graphics.text(font, "BATTERY " + robot.getBatteryLevel() + "%", x + 144, y + 57,
                    0xFF303943, false);
            graphics.fill(x + 144, y + 72, x + 200, y + 78, 0xFF68717A);
            int width = 56 * robot.getBatteryLevel() / 100;
            if (width > 0) graphics.fill(x + 144, y + 72, x + 144 + width, y + 78, ACCENT);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.buttonInfo().button() == InputConstants.MOUSE_BUTTON_LEFT) {
            double mouseX = event.x() - leftPos;
            double mouseY = event.y() - topPos;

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
