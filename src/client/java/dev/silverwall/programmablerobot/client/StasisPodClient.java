package dev.silverwall.programmablerobot.client;

import dev.silverwall.programmablerobot.client.screen.StasisPodScreen;
import dev.silverwall.programmablerobot.client.screen.StasisTransitionScreen;
import dev.silverwall.programmablerobot.network.StasisControlPayload;
import dev.silverwall.programmablerobot.network.StasisPodLinkPayload;
import dev.silverwall.programmablerobot.network.StasisPodOpenPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.input.InputConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Pose;
import org.lwjgl.glfw.GLFW;

/** Client camera, keyboard routing and link transition handling. */
public final class StasisPodClient {
    private static final int FORWARD = 1;
    private static final int BACK = 2;
    private static final int LEFT = 4;
    private static final int RIGHT = 8;
    private static final int JUMP = 16;
    private static final int ATTACK = 32;
    private static final int USE = 64;

    private static boolean podSession;
    private static boolean remoteControl;
    private static int remoteRobotId = -1;
    private static BlockPos activePodPos;
    private static InputConstants.Key previousInventoryKey;
    private static boolean inventoryKeySaved;
    private static boolean previousE;
    private static int tickCounter;
    private static StasisPodScreen pendingPodScreen;
    private static CameraType previousCameraType;
    private static boolean previousNoPhysics;
    private static boolean previousNoGravity;
    private static boolean localBodyStateSaved;

    private StasisPodClient() {}

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(StasisPodOpenPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    beginLocalPodSession(context.client());
                    pendingPodScreen = new StasisPodScreen(payload.pos(), payload.robots());
                    activePodPos = payload.pos();
                    if (!(context.client().screen instanceof StasisTransitionScreen)) {
                        context.client().setScreen(pendingPodScreen);
                        pendingPodScreen = null;
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(StasisPodLinkPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    Minecraft client = context.client();
                    if (payload.linked()) {
                        beginLocalPodSession(client);
                        remoteControl = true;
                        remoteRobotId = payload.robotEntityId();
                        saveAndDisablePlayerInventory(client.options);
                        if (previousCameraType == null) previousCameraType = client.options.getCameraType();
                        client.options.setCameraType(CameraType.FIRST_PERSON);
                        client.setScreen(new StasisTransitionScreen(true, false));
                    } else {
                        remoteControl = false;
                        remoteRobotId = -1;
                        previousE = false;
                        if (!payload.showPodMenu()) {
                            endLocalPodSession(client);
                        } else {
                            client.options.setCameraType(CameraType.FIRST_PERSON);
                        }
                        client.setScreen(new StasisTransitionScreen(false, payload.showPodMenu()));
                    }
                }));

        ClientTickEvents.END_CLIENT_TICK.register(StasisPodClient::tick);
    }

    private static void beginLocalPodSession(Minecraft client) {
        if (!podSession) {
            podSession = true;
            if (client.player != null) {
                previousNoPhysics = client.player.noPhysics;
                previousNoGravity = client.player.isNoGravity();
                localBodyStateSaved = true;
            }
            if (previousCameraType == null) previousCameraType = client.options.getCameraType();
        }
    }

    private static void endLocalPodSession(Minecraft client) {
        podSession = false;
        remoteControl = false;
        remoteRobotId = -1;
        previousE = false;
        if (client.player != null && localBodyStateSaved) {
            client.player.noPhysics = previousNoPhysics;
            client.player.setNoGravity(previousNoGravity);
            localBodyStateSaved = false;
        }
        if (previousCameraType != null) {
            client.options.setCameraType(previousCameraType);
            previousCameraType = null;
        }
        restorePlayerInventory(client.options);
    }

    private static void tick(Minecraft client) {
        if (!podSession || client.player == null || client.level == null) return;

        // Freeze the real player locally even while the selector or inventory is open.
        client.player.noPhysics = true;
        client.player.setNoGravity(true);
        client.player.setPose(Pose.SLEEPING);
        client.player.setDeltaMovement(0.0D, 0.0D, 0.0D);

        if (!remoteControl || client.screen != null || client.getCameraEntity() == null) return;
        if (++tickCounter % 2 != 0) return;

        int buttons = 0;
        if (client.options.keyUp.isDown()) buttons |= FORWARD;
        if (client.options.keyDown.isDown()) buttons |= BACK;
        if (client.options.keyLeft.isDown()) buttons |= LEFT;
        if (client.options.keyRight.isDown()) buttons |= RIGHT;
        if (client.options.keyJump.isDown()) buttons |= JUMP;
        if (client.options.keyAttack.isDown()) buttons |= ATTACK;
        if (client.options.keyUse.isDown()) buttons |= USE;

        boolean eDown = GLFW.glfwGetKey(client.getWindow().getWindow(), GLFW.GLFW_KEY_E) == GLFW.GLFW_PRESS;
        boolean openInventory = eDown && !previousE;
        previousE = eDown;

        var camera = client.getCameraEntity();
        ClientPlayNetworking.send(new StasisControlPayload(remoteRobotId, buttons,
                camera.getYRot(), camera.getXRot(), openInventory));
    }

    private static void saveAndDisablePlayerInventory(Options options) {
        if (inventoryKeySaved) return;
        previousInventoryKey = options.keyInventory.getKey();
        options.keyInventory.setKey(InputConstants.UNKNOWN);
        inventoryKeySaved = true;
    }

    private static void restorePlayerInventory(Options options) {
        if (!inventoryKeySaved) return;
        options.keyInventory.setKey(previousInventoryKey);
        inventoryKeySaved = false;
        previousInventoryKey = null;
    }

    public static void finishTransition(boolean showPodMenu) {
        Minecraft client = Minecraft.getInstance();
        if (showPodMenu && pendingPodScreen != null) {
            client.setScreen(pendingPodScreen);
            pendingPodScreen = null;
        } else {
            client.setScreen(null);
            pendingPodScreen = null;
        }
    }
}
