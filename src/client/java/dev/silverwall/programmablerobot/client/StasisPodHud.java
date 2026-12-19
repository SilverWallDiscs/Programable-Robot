package dev.silverwall.programmablerobot.client;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.upgrade.RobotUpgrade;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Robot telemetry HUD and distance-dependent analog static while remotely piloting. */
public final class StasisPodHud {
    private static final int ATLAS_SIZE = 256;
    private static final Identifier HUD_ATLAS =
            Identifier.fromNamespaceAndPath("programmable_robot", "hud/robot_hud_atlas.png");
    private static final Identifier STATIC_GRAIN =
            Identifier.fromNamespaceAndPath("programmable_robot", "hud/static_grain.png");

    private StasisPodHud() { }

    public static void register() {
        // The robot replaces the player's survival interface while piloting.
        hideVanillaWhenPiloting(VanillaHudElements.HEALTH_BAR);
        hideVanillaWhenPiloting(VanillaHudElements.ARMOR_BAR);
        hideVanillaWhenPiloting(VanillaHudElements.FOOD_BAR);
        hideVanillaWhenPiloting(VanillaHudElements.AIR_BAR);
        hideVanillaWhenPiloting(VanillaHudElements.MOUNT_HEALTH);
        hideVanillaWhenPiloting(VanillaHudElements.HOTBAR);
        HudElementRegistry.addLast(ProgrammableRobot.id("stasis_pod_hud"), StasisPodHud::render);
    }

    private static void hideVanillaWhenPiloting(Identifier elementId) {
        HudElementRegistry.replaceElement(elementId, original -> graphics -> {
            if (!StasisPodClient.isRemoteControl()) {
                original.extractRenderState(graphics);
            }
        });
    }

    private static void render(GuiGraphicsExtractor graphics) {
        Minecraft client = Minecraft.getInstance();
        if (!StasisPodClient.isRemoteControl() || StasisPodClient.isTransitionActive()
                || client.level == null) return;
        if (!(client.level.getEntity(StasisPodClient.getRemoteRobotId()) instanceof RobotEntity robot)) return;

        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();
        double podDistance = StasisPodClient.getDistanceToPod(robot);

        // The signal noise is drawn first, so the HUD stays crisp above it.
        double noiseStart = robot.hasUpgrade(RobotUpgrade.ANTENNA) ? 110.0D : 30.0D;
        double noiseFull = robot.hasUpgrade(RobotUpgrade.ANTENNA) ? 120.0D : 40.0D;
        renderStaticGrain(graphics, screenWidth, screenHeight, podDistance, noiseStart, noiseFull);
        renderFrame(graphics, screenWidth, screenHeight);
        renderTelemetry(graphics, client, robot, screenWidth, screenHeight, podDistance);
    }

    /**
     * The signal noise fades in during the final 10 blocks of the available pod link:
     * 30-40 blocks normally, or 110-120 blocks while the robot has an antenna.
     */
    private static void renderStaticGrain(GuiGraphicsExtractor graphics, int width, int height,
                                          double distance, double noiseStart, double noiseFull) {
        if (!Double.isFinite(distance) || distance < noiseStart) return;

        float progress = Math.max(0.0F, Math.min(1.0F,
                (float) ((distance - noiseStart) / Math.max(1.0D, noiseFull - noiseStart))));
        float opacity = 0.20F + progress * 0.79F;
        int alpha = Math.max(0, Math.min(255, Math.round(opacity * 255.0F)));
        int color = (alpha << 24) | 0x00FFFFFF;

        // Draw the 256x256 grain as a real repeating tile, cropping only the
        // final row/column so the source texels are never stretched.
        for (int y = 0; y < height; y += ATLAS_SIZE) {
            int tileHeight = Math.min(ATLAS_SIZE, height - y);
            for (int x = 0; x < width; x += ATLAS_SIZE) {
                int tileWidth = Math.min(ATLAS_SIZE, width - x);
                graphics.blit(GuiPipeline.TEXTURED, STATIC_GRAIN,
                        x, y, 0.0F, 0.0F,
                        tileWidth, tileHeight, tileWidth, tileHeight,
                        ATLAS_SIZE, ATLAS_SIZE, color);
            }
        }
    }

    private static void renderFrame(GuiGraphicsExtractor graphics, int width, int height) {
        // Four independent corner brackets.
        blitAtlas(graphics, 0, 0, 32, 32, 8, 8);
        blitAtlas(graphics, 34, 0, 32, 32, width - 40, 8);
        blitAtlas(graphics, 68, 0, 32, 32, 8, height - 40);
        blitAtlas(graphics, 102, 0, 32, 32, width - 40, height - 40);

        // Keep Minecraft's vanilla crosshair untouched; the atlas reticle is intentionally unused.

        // Mechanical monitoring decorations on the upper-right and right edge.
        blitAtlas(graphics, 68, 64, 56, 20, width - 88, 48);
        blitAtlas(graphics, 148, 36, 16, 64, width - 28, height / 2 - 32);
    }

    private static void renderTelemetry(GuiGraphicsExtractor graphics, Minecraft client,
                                        RobotEntity robot, int width, int height, double podDistance) {
        int capacity = robot.getBatteryCapacity();
        int battery = Math.max(0, Math.min(capacity, robot.getBatteryLevel()));
        float maxHealth = Math.max(1.0F, robot.getMaxHealth());
        float health = Math.max(0.0F, Math.min(maxHealth, robot.getHealth()));
        float healthPercent = health / maxHealth;

        drawBar(graphics, client, "BATTERY", battery + "/" + capacity,
                battery / (float) Math.max(1, capacity), 42, 48);
        drawBar(graphics, client, "HULL", Math.round(health) + "/" + Math.round(maxHealth),
                healthPercent, 42, 84);

        int servoX = width - 88;
        graphics.text(client.font, "SERVO MONITOR", servoX, 34, 0xFFD2ECFF);
        graphics.text(client.font, "ALL SYSTEMS", servoX, 72, 0xFF75BFFF);
        graphics.text(client.font, "JETPACK  " + (robot.isJetpackEnabled() ? "ON" : "OFF"),
                servoX, 88, robot.isJetpackEnabled() ? 0xFF73E6A3 : 0xFF9AAAB8);

        String linkText = "POD LINK  " + Math.round(podDistance) + "m";
        graphics.text(client.font, linkText, 42, height - 34, 0xFFB7DFFF);

        // One compact equipment window for the robot's active hand slot.
        int slotX = width / 2 - 12;
        int slotY = height - 34;
        graphics.fill(slotX - 3, slotY - 3, slotX + 21, slotY + 21, 0xCC06111B);
        graphics.fill(slotX - 2, slotY - 2, slotX + 20, slotY + 20, 0xFF329FFF);
        graphics.fill(slotX - 1, slotY - 1, slotX + 19, slotY + 19, 0xFF0D1C2A);
        ItemStack hand = robot.getRobotHand();
        if (!hand.isEmpty()) {
            graphics.item(hand, slotX + 1, slotY + 1);
            graphics.itemDecorations(client.font, hand, slotX + 1, slotY + 1);
        }
    }

    private static void drawBar(GuiGraphicsExtractor graphics, Minecraft client, String label,
                                String value, float progress, int x, int y) {
        graphics.text(client.font, label, x, y - 12, 0xFFD2ECFF);
        int valueX = x + 72 - client.font.width(value);
        graphics.text(client.font, value, valueX, y - 12, 0xFF75BFFF);
        blitAtlas(graphics, 68, 36, 72, 12, x, y);

        int fillWidth = Math.round(68.0F * Math.max(0.0F, Math.min(1.0F, progress)));
        if (fillWidth > 0) {
            graphics.blit(GuiPipeline.TEXTURED, HUD_ATLAS,
                    x + 2, y + 2, 68.0F, 50.0F,
                    fillWidth, 8, fillWidth, 8,
                    ATLAS_SIZE, ATLAS_SIZE, 0xFFFFFFFF);
        }
    }

    private static void blitAtlas(GuiGraphicsExtractor graphics, int u, int v, int sourceWidth,
                                  int sourceHeight, int x, int y) {
        graphics.blit(GuiPipeline.TEXTURED, HUD_ATLAS,
                x, y, (float) u, (float) v,
                sourceWidth, sourceHeight, sourceWidth, sourceHeight,
                ATLAS_SIZE, ATLAS_SIZE, 0xFFFFFFFF);
    }
}
