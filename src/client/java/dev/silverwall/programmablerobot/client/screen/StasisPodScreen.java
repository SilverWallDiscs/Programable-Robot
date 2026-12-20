package dev.silverwall.programmablerobot.client.screen;

import dev.silverwall.programmablerobot.network.StasisPodActionPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Robot chooser shown while the player's body is secured inside the open pod. */
public final class StasisPodScreen extends Screen {
    private record RobotChoice(int entityId, String name, int battery, String distance) {}
    private static final int PAGE_SIZE = 6;

    private final BlockPos podPos;
    private final List<RobotChoice> robots = new ArrayList<>();
    private int panelX;
    private int panelY;
    private int page;

    public StasisPodScreen(BlockPos podPos, String roster) {
        super(Component.literal("Stasis Pod Link"));
        this.podPos = podPos;
        for (String line : roster.split("\\R")) {
            String[] fields = line.split("\\|", 4);
            if (fields.length < 4) continue;
            try {
                robots.add(new RobotChoice(Integer.parseInt(fields[0]), fields[1],
                        Integer.parseInt(fields[2]), fields[3]));
            } catch (NumberFormatException ignored) {
                // Ignore malformed roster rows; the server remains authoritative.
            }
        }
    }

    @Override
    protected void init() {
        super.init();
        panelX = (width - 344) / 2;
        panelY = (height - 264) / 2;
        int start = page * PAGE_SIZE;
        int end = Math.min(robots.size(), start + PAGE_SIZE);
        for (int i = start; i < end; i++) {
            RobotChoice robot = robots.get(i);
            String label = robot.name() + "  |  BAT " + robot.battery() + "%  |  " + robot.distance() + "m";
            int row = i - start;
            addRenderableWidget(Button.builder(Component.literal(label), button -> {
                ClientPlayNetworking.send(new StasisPodActionPayload(podPos, "connect", robot.entityId()));
                onClose();
            }).bounds(panelX + 22, panelY + 70 + row * 23, 300, 21).build());
        }

        addRenderableWidget(Button.builder(Component.literal("ACTUALIZAR"), button ->
                        ClientPlayNetworking.send(new StasisPodActionPayload(podPos, "refresh", -1)))
                .bounds(panelX + 70, panelY + 218, 86, 18).build());

        if (page > 0) {
            addRenderableWidget(Button.builder(Component.literal("<"), button -> {
                page--;
                rebuildPage();
            }).bounds(panelX + 22, panelY + 218, 28, 18).build());
        }
        if (end < robots.size()) {
            addRenderableWidget(Button.builder(Component.literal(">"), button -> {
                page++;
                rebuildPage();
            }).bounds(panelX + 294, panelY + 218, 28, 18).build());
        }
        addRenderableWidget(Button.builder(Component.literal("SALIR DE LA CAPSULA"), button ->
                        ClientPlayNetworking.send(new StasisPodActionPayload(podPos, "exit_pod", -1)))
                .bounds(panelX + 86, panelY + 235, 172, 20).build());
    }

    private void rebuildPage() {
        clearWidgets();
        init();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        graphics.fill(0, 0, width, height, 0xB8000000);
        graphics.fill(panelX, panelY, panelX + 344, panelY + 264, 0xFF101923);
        graphics.fill(panelX + 2, panelY + 2, panelX + 342, panelY + 34, 0xFF1C3546);
        graphics.fill(panelX + 2, panelY + 35, panelX + 342, panelY + 36, 0xFF39D1D8);
        super.extractRenderState(graphics);
        graphics.text(font, "STASIS POD // NEURAL LINK", panelX + 12, panelY + 12, 0xFFEAFBFF, false);
        graphics.text(font, "ROBOTS DISPONIBLES  ·  RADIO 40 BLOQUES",
                panelX + 20, panelY + 47, 0xFF73DDE3, false);
        if (robots.isEmpty()) {
            graphics.text(font, "No hay robots disponibles. Los robots ejecutando programas no pueden pilotarse.",
                    panelX + 24, panelY + 98, 0xFFB8C6D1, false);
        } else {
            int pages = (robots.size() + PAGE_SIZE - 1) / PAGE_SIZE;
            graphics.text(font, "PAGINA " + (page + 1) + " / " + pages,
                    panelX + 168, panelY + 222, 0xFF91A7B5, false);
        }
        graphics.text(font, "ESC no cancela la sesion; usa SALIR DE LA CAPSULA.",
                panelX + 24, panelY + 250, 0xFF8596A4, false);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (event.isEscape()) return true;
        return super.keyPressed(event);
    }
}
