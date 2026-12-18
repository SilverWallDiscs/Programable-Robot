package dev.silverwall.programmablerobot.client;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Independent telemetry display for the robot being piloted remotely. */
public final class StasisPodHud {
    private StasisPodHud() { }

    public static void register() {
        HudElementRegistry.addLast(ProgrammableRobot.id("stasis_pod_hud"), StasisPodHud::render);
    }

    private static void render(GuiGraphicsExtractor graphics) {
        Minecraft client = Minecraft.getInstance();
        if (!StasisPodClient.isRemoteControl() || client.gui.hud.isHidden() || client.level == null) return;
        if (!(client.level.getEntity(StasisPodClient.getRemoteRobotId()) instanceof RobotEntity robot)) return;

        int x = 10, y = 10, width = 184, height = 58;
        int battery = Math.max(0, Math.min(100, robot.getBatteryLevel()));
        int barWidth = 164;
        int filled = Math.round(barWidth * battery / 100.0F);
        int color = battery <= 20 ? 0xFFFF5B62 : 0xFF43D9E8;

        graphics.fill(x, y, x + width, y + height, 0xB80A111A);
        graphics.fill(x, y, x + width, y + 2, 0xFF39C9D9);
        graphics.text(client.font, "CONTROL REMOTO", x + 8, y + 6, 0xFF83E8F2);
        graphics.text(client.font, robot.getRobotName(), x + 8, y + 18, 0xFFFFFFFF);
        graphics.text(client.font, "BATERIA " + battery + "%", x + 8, y + 31, color);
        graphics.fill(x + 8, y + 43, x + 8 + barWidth, y + 48, 0xFF263746);
        if (filled > 0) graphics.fill(x + 8, y + 43, x + 8 + filled, y + 48, color);
        graphics.text(client.font, "WASD mover  ESPACIO saltar  E inventario",
                x + 8, y + 50, 0xFF9EB4C2);
    }
}
