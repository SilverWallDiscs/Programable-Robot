package dev.silverwall.programmablerobot.client;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Compact robot health, battery and one-slot equipment HUD. */
public final class StasisPodHud {
    private static final Identifier HEART_CONTAINER =
            Identifier.fromNamespaceAndPath("minecraft", "hud/heart/container");
    private static final Identifier HEART_FULL =
            Identifier.fromNamespaceAndPath("minecraft", "hud/heart/full");
    private static final Identifier HEART_HALF =
            Identifier.fromNamespaceAndPath("minecraft", "hud/heart/half");

    private StasisPodHud() { }

    public static void register() {
        // Hide only the vanilla survival bars that the robot HUD replaces. The
        // original HUD elements remain intact and are restored outside the link.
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
        if (!StasisPodClient.isRemoteControl() || client.level == null) return;
        if (!(client.level.getEntity(StasisPodClient.getRemoteRobotId()) instanceof RobotEntity robot)) return;

        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();
        int battery = Math.max(0, Math.min(100, robot.getBatteryLevel()));

        // Battery telemetry is compact and transparent; no full-width backing strip.
        int batteryX = screenWidth / 2 + 36;
        int batteryY = screenHeight - 38;
        graphics.text(client.font, "BAT " + battery + "%", batteryX, batteryY - 1, 0xFFE4F5F8);
        graphics.fill(batteryX, batteryY + 11, batteryX + 58, batteryY + 16, 0x99293B47);
        int batteryWidth = 58 * battery / 100;
        if (batteryWidth > 0) {
            graphics.fill(batteryX, batteryY + 11, batteryX + batteryWidth, batteryY + 16,
                    battery <= 20 ? 0xFFFF5B62 : 0xFF43D9E8);
        }

        // Draw robot health with the same heart sprites as the vanilla HUD.
        float maximumHealth = Math.max(1.0F, robot.getMaxHealth());
        float health = Math.max(0.0F, Math.min(maximumHealth, robot.getHealth()));
        int heartCount = Math.min(20, (int) Math.ceil(maximumHealth / 2.0F));
        int heartX = screenWidth / 2 - 91;
        int heartY = screenHeight - 39;
        for (int i = 0; i < heartCount; i++) {
            int x = heartX + i * 8;
            graphics.blitSprite(GuiPipeline.TEXTURED, HEART_CONTAINER, x, heartY, 9, 9);
            float remaining = health - i * 2.0F;
            if (remaining >= 2.0F) {
                graphics.blitSprite(GuiPipeline.TEXTURED, HEART_FULL, x, heartY, 9, 9);
            } else if (remaining >= 1.0F) {
                graphics.blitSprite(GuiPipeline.TEXTURED, HEART_HALF, x, heartY, 9, 9);
            }
        }

        // One equipment slot, matching the robot's single held-hand slot.
        int slotX = screenWidth / 2 - 12;
        int slotY = screenHeight - 28;
        graphics.fill(slotX - 3, slotY - 3, slotX + 21, slotY + 21, 0xFF05090D);
        graphics.fill(slotX - 2, slotY - 2, slotX + 20, slotY + 20, 0xFF8FA4AE);
        graphics.fill(slotX - 1, slotY - 1, slotX + 19, slotY + 19, 0xFF182832);
        ItemStack hand = robot.getRobotHand();
        if (!hand.isEmpty()) {
            graphics.item(hand, slotX + 1, slotY + 1);
            graphics.itemDecorations(client.font, hand, slotX + 1, slotY + 1);
        }
    }
}
