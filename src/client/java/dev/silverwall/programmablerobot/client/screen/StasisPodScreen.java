package dev.silverwall.programmablerobot.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.silverwall.programmablerobot.client.StasisPodClientState;
import dev.silverwall.programmablerobot.network.StasisPodActionPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class StasisPodScreen extends Screen {
    private record RobotChoice(UUID id, String name, int battery, int distance) {}
    private final BlockPos podPos;
    private final List<RobotChoice> robots = new ArrayList<>();
    private int panelX, panelY, panelWidth, panelHeight;

    public StasisPodScreen(BlockPos podPos, String encodedRobots) {
        super(Component.literal("Stasis Pod"));
        this.podPos = podPos;
        if (encodedRobots != null) {
            for (String line : encodedRobots.split("\\R")) {
                String[] parts = line.split("\\|", 4);
                if (parts.length != 4) continue;
                try {
                    robots.add(new RobotChoice(UUID.fromString(parts[0]), parts[1],
                            Integer.parseInt(parts[2]), Integer.parseInt(parts[3])));
                } catch (IllegalArgumentException ignored) {}
            }
        }
    }

    @Override
    protected void init() {
        panelWidth = Math.min(370, width - 24);
        panelHeight = Math.min(280, height - 24);
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        graphics.fill(0, 0, width, height, 0xC9000509);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, 0xFF0B1821);
        graphics.fill(panelX + 2, panelY + 2, panelX + panelWidth - 2, panelY + 38, 0xFF16303C);
        graphics.fill(panelX + 8, panelY + 44, panelX + panelWidth - 8, panelY + panelHeight - 42, 0xFF101F29);
        graphics.text(font, "STASIS POD  /  NEURAL LINK", panelX + 14, panelY + 14, 0xFF8AE9F0, false);
        graphics.text(font, "SELECT A ROBOT · RANGE 40 BLOCKS",
                panelX + 14, panelY + 48, 0xFFB8CBD2, false);

        if (robots.isEmpty()) {
            graphics.text(font, "NO AVAILABLE ROBOTS IN RANGE", panelX + 20, panelY + 94,
                    0xFFFFB36B, false);
            graphics.text(font, "Deploy a robot within 40 blocks and refresh.",
                    panelX + 20, panelY + 110, 0xFF8299A4, false);
        } else {
            int y = panelY + 70;
            int max = Math.max(0, (panelHeight - 122) / 30);
            for (int i = 0; i < Math.min(max, robots.size()); i++) {
                RobotChoice robot = robots.get(i);
                int rowTop = y + i * 30;
                graphics.fill(panelX + 13, rowTop, panelX + panelWidth - 13, rowTop + 26, 0xFF1D3642);
                graphics.fill(panelX + 13, rowTop, panelX + 16, rowTop + 26, 0xFF51C8D1);
                graphics.text(font, robot.name(), panelX + 23, rowTop + 5, 0xFFE5F2F5, false);
                graphics.text(font, "BAT " + robot.battery() + "%   ·   " + robot.distance() + "m",
                        panelX + panelWidth - 120, rowTop + 5, 0xFF83C6CF, false);
            }
        }

        int buttonY = panelY + panelHeight - 31;
        graphics.fill(panelX + 13, buttonY, panelX + panelWidth - 13, buttonY + 20, 0xFF253D48);
        graphics.text(font, "EXIT POD", panelX + panelWidth / 2 - 24, buttonY + 6, 0xFFFFD1A5, false);
        graphics.text(font, "Your body remains here during remote control.",
                panelX + 14, panelY + panelHeight - 48, 0xFF718D99, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.buttonInfo().button() != InputConstants.MOUSE_BUTTON_LEFT) return true;
        int mouseX = (int) event.x();
        int mouseY = (int) event.y();
        int buttonY = panelY + panelHeight - 31;
        if (mouseX >= panelX + 13 && mouseX < panelX + panelWidth - 13 &&
                mouseY >= buttonY && mouseY < buttonY + 20) {
            ClientPlayNetworking.send(new StasisPodActionPayload(podPos, "exit", StasisPodClientState.ZERO_UUID));
            return true;
        }

        int listY = panelY + 70;
        int row = (mouseY - listY) / 30;
        int max = Math.max(0, (panelHeight - 122) / 30);
        if (mouseY >= listY && row >= 0 && row < Math.min(max, robots.size()) &&
                mouseX >= panelX + 13 && mouseX < panelX + panelWidth - 13) {
            RobotChoice selected = robots.get(row);
            StasisPodClientState.beginLinking(podPos, selected.id());
            ClientPlayNetworking.send(new StasisPodActionPayload(podPos, "select", selected.id()));
            return true;
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // Do not allow Escape to strand the player in an occupied capsule.
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
