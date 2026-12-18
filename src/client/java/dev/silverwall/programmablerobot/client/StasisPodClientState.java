package dev.silverwall.programmablerobot.client;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.client.screen.StasisPodScreen;
import dev.silverwall.programmablerobot.client.screen.StasisPodTransitionScreen;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.network.RobotRemoteInputPayload;
import dev.silverwall.programmablerobot.network.StasisPodActionPayload;
import dev.silverwall.programmablerobot.network.StasisPodUiPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public final class StasisPodClientState {
    public static final UUID ZERO_UUID = new UUID(0L, 0L);
    private static boolean registered;
    private static boolean remoteActive;
    private static UUID robotId = ZERO_UUID;
    private static BlockPos podPos = BlockPos.ZERO;
    private static int inputTicks;

    private StasisPodClientState() {}

    public static void register() {
        if (registered) return;
        registered = true;

        ClientPlayNetworking.registerGlobalReceiver(StasisPodUiPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> handleUi(payload));
        });

        HudElementRegistry.replaceElement(VanillaHudElements.FOOD_BAR, original -> graphics -> {
            if (!remoteActive) original.extractRenderState(graphics);
        });
        HudElementRegistry.attachElementAfter(VanillaHudElements.FOOD_BAR,
                ProgrammableRobot.id("remote_battery_hud"), StasisPodClientState::renderBatteryHud);

        ClientTickEvents.END_CLIENT_TICK.register(StasisPodClientState::tick);
    }

    public static void beginLinking(BlockPos pos, UUID selectedRobot) {
        podPos = pos.immutable();
        robotId = selectedRobot;
        remoteActive = false;
        Minecraft.getInstance().setScreen(new StasisPodTransitionScreen(true));
    }

    public static boolean isRemoteActive() {
        return remoteActive;
    }

    private static void handleUi(StasisPodUiPayload payload) {
        Minecraft client = Minecraft.getInstance();
        switch (payload.mode()) {
            case "selector" -> {
                remoteActive = false;
                robotId = ZERO_UUID;
                podPos = payload.pos();
                client.setScreen(new StasisPodScreen(payload.pos(), payload.robots()));
            }
            case "linking" -> {
                remoteActive = false;
                podPos = payload.pos();
                robotId = payload.robotId();
                if (!(client.screen instanceof StasisPodTransitionScreen)) {
                    client.setScreen(new StasisPodTransitionScreen(true));
                }
            }
            case "linked" -> {
                remoteActive = true;
                podPos = payload.pos();
                robotId = payload.robotId();
                inputTicks = 0;
                client.setScreen(null);
            }
            case "returning" -> {
                remoteActive = false;
                client.setScreen(new StasisPodTransitionScreen(false));
            }
            case "exited" -> {
                remoteActive = false;
                robotId = ZERO_UUID;
                podPos = BlockPos.ZERO;
                client.setScreen(null);
            }
        }
    }

    private static void tick(Minecraft client) {
        if (!remoteActive || client.player == null || client.level == null) return;
        if (client.screen == null && client.options.keyInventory.consumeClick()) {
            ClientPlayNetworking.send(new StasisPodActionPayload(podPos, "inventory", robotId));
        }

        // Read the same movement keys the player uses, but send the command to
        // the server-owned robot rather than moving the physical operator.
        float forward = (client.options.keyUp.isDown() ? 1.0F : 0.0F)
                - (client.options.keyDown.isDown() ? 1.0F : 0.0F);
        float strafe = (client.options.keyRight.isDown() ? 1.0F : 0.0F)
                - (client.options.keyLeft.isDown() ? 1.0F : 0.0F);
        boolean jump = client.options.keyJump.isDown();
        boolean attack = client.options.keyAttack.isDown();
        boolean use = client.options.keyUse.isDown();
        ClientPlayNetworking.send(new RobotRemoteInputPayload(
                robotId, forward, strafe,
                client.player.getYRot(), client.player.getXRot(),
                jump, attack, use
        ));

        // The player's real body is kept in its capsule by the server.
        client.player.setDeltaMovement(Vec3.ZERO);
        inputTicks++;
    }

    private static void renderBatteryHud(GuiGraphicsExtractor graphics) {
        if (!remoteActive) return;
        Minecraft client = Minecraft.getInstance();
        int battery = 0;
        if (client.getCameraEntity() instanceof RobotEntity robot) battery = robot.getBatteryLevel();
        int x = client.getWindow().getGuiScaledWidth() / 2 - 91;
        int y = client.getWindow().getGuiScaledHeight() - 49;
        graphics.fill(x, y, x + 182, y + 7, 0xCC07131B);
        graphics.fill(x + 1, y + 1, x + 181, y + 6, 0xFF223642);
        int barWidth = Math.max(0, Math.min(180, battery * 180 / 100));
        int color = battery > 30 ? 0xFF49D4C5 : 0xFFFF9B59;
        if (barWidth > 0) graphics.fill(x + 1, y + 1, x + 1 + barWidth, y + 6, color);
        String label = "ROBOT BATTERY  " + battery + "%";
        graphics.text(client.font, label, x, y - 12, 0xFFBCEAF0, false);
        graphics.text(client.font, "E  ROBOT INVENTORY     ESC / DISCONNECT IN MENU",
                x - 12, y + 10, 0xFF8AA8B3, false);
    }
}
