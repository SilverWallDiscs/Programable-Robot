package dev.silverwall.programmablerobot.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.silverwall.programmablerobot.client.screen.StasisPodScreen;
import dev.silverwall.programmablerobot.client.screen.StasisTransitionScreen;
import dev.silverwall.programmablerobot.menu.RobotMenu;
import dev.silverwall.programmablerobot.menu.StasisContainerMenu;
import dev.silverwall.programmablerobot.network.StasisControlPayload;
import dev.silverwall.programmablerobot.network.StasisPodLinkPayload;
import dev.silverwall.programmablerobot.network.StasisPodOpenPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Pose;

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
    private static boolean transitionActive;
    private static int remoteRobotId = -1;
    private static InputConstants.Key previousInventoryKey;
    private static boolean inventoryKeySaved;
    private static boolean pendingInventoryOpen;
    private static boolean cameraAlignedForRobot;
    private static StasisPodScreen pendingPodScreen;
    private static CameraType previousCameraType;
    private static boolean previousNoPhysics;
    private static boolean previousNoGravity;
    private static boolean localBodyStateSaved;
    private static KeyMapping remoteInventoryKey;
    private static InputConstants.Key remoteInventoryBinding;

    private StasisPodClient() {}

    public static void initialize() {
        remoteInventoryKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.programmable_robot.remote_inventory",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_E,
                KeyMapping.Category.MISC
        ));
        remoteInventoryBinding = KeyMappingHelper.getBoundKeyOf(remoteInventoryKey);
        remoteInventoryKey.setKey(InputConstants.UNKNOWN);

        ClientPlayNetworking.registerGlobalReceiver(StasisPodOpenPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    beginLocalPodSession(context.client());
                    pendingPodScreen = new StasisPodScreen(payload.pos(), payload.robots());
                    if (!transitionActive) {
                        context.client().setScreenAndShow(pendingPodScreen);
                        pendingPodScreen = null;
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(StasisPodLinkPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    Minecraft client = context.client();
                    if (payload.linked()) {
                        beginLocalPodSession(client);
                        if (remoteInventoryBinding != null) remoteInventoryKey.setKey(remoteInventoryBinding);
                        remoteControl = true;
                        cameraAlignedForRobot = false;
                        transitionActive = true;
                        remoteRobotId = payload.robotEntityId();
                        pendingInventoryOpen = false;
                        saveAndDisablePlayerInventory(client.options);
                        client.options.setCameraType(CameraType.FIRST_PERSON);
                        client.setScreenAndShow(new StasisTransitionScreen(true, false));
                    } else {
                        remoteControl = false;
                        remoteRobotId = -1;
                        pendingInventoryOpen = false;
                        restorePlayerInventory(client.options);
                        remoteInventoryKey.setKey(InputConstants.UNKNOWN);
                        cameraAlignedForRobot = false;
                        if (client.player != null) client.setCameraEntity(client.player);
                        transitionActive = true;
                        if (!payload.showPodMenu()) {
                            endLocalPodSession(client);
                        } else {
                            client.options.setCameraType(CameraType.FIRST_PERSON);
                        }
                        client.setScreenAndShow(new StasisTransitionScreen(false, payload.showPodMenu()));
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
        cameraAlignedForRobot = false;
        if (client.player != null) client.setCameraEntity(client.player);
        pendingInventoryOpen = false;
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
        if (remoteInventoryKey != null) remoteInventoryKey.setKey(InputConstants.UNKNOWN);
    }

    private static void tick(Minecraft client) {
        if (!podSession || client.player == null || client.level == null) return;

        // Freeze the real player locally even while the selector or inventory is open.
        client.player.noPhysics = true;
        client.player.setNoGravity(true);
        client.player.setPose(Pose.STANDING);
        client.player.setDeltaMovement(0.0D, 0.0D, 0.0D);

        if (remoteControl) syncCameraToRobot();

        // E toggles the remote inventory in both directions; it remains independent
        // of the vanilla inventory binding, which is restored as soon as the pilot returns.
        if (remoteControl && !transitionActive && remoteInventoryKey != null
                && remoteInventoryKey.consumeClick()) {
            if (isRemoteMenuOpen(client)) {
                pendingInventoryOpen = false;
                if (client.gui.screen() != null) client.gui.screen().onClose();
                else client.player.closeContainer();
                return;
            }
            pendingInventoryOpen = true;
        }

        // The selector is still open while the player is physically in the pod.
        // E should be able to show the ordinary player inventory in that state.
        if (!remoteControl && podSession && client.gui.screen() instanceof StasisPodScreen
                && client.options.keyInventory.consumeClick()) {
            client.setScreenAndShow(new InventoryScreen(client.player));
            return;
        }

        boolean canSendControl = remoteControl && !transitionActive
                && !isRemoteMenuOpen(client) && client.getCameraEntity() != null;
        if (!canSendControl) {
            pendingInventoryOpen = false;
            return;
        }
        int buttons = 0;
        if (client.options.keyUp.isDown()) buttons |= FORWARD;
        if (client.options.keyDown.isDown()) buttons |= BACK;
        if (client.options.keyLeft.isDown()) buttons |= LEFT;
        if (client.options.keyRight.isDown()) buttons |= RIGHT;
        if (client.options.keyJump.isDown()) buttons |= JUMP;
        if (client.options.keyAttack.isDown()) buttons |= ATTACK;
        if (client.options.keyUse.isDown()) buttons |= USE;

        boolean openInventory = pendingInventoryOpen;
        pendingInventoryOpen = false;
        ClientPlayNetworking.send(new StasisControlPayload(remoteRobotId, buttons,
                client.player.getYRot(), client.player.getXRot(), openInventory));
    }

    private static boolean isRemoteMenuOpen(Minecraft client) {
        if (client.player == null) return false;
        return (client.player.containerMenu instanceof RobotMenu robotMenu && robotMenu.isRemoteMode())
                || client.player.containerMenu instanceof StasisContainerMenu;
    }

    private static void saveAndDisablePlayerInventory(Options options) {
        if (inventoryKeySaved) return;
        previousInventoryKey = KeyMappingHelper.getBoundKeyOf(options.keyInventory);
        options.keyInventory.setKey(InputConstants.UNKNOWN);
        inventoryKeySaved = true;
    }

    private static void restorePlayerInventory(Options options) {
        if (!inventoryKeySaved) return;
        options.keyInventory.setKey(previousInventoryKey);
        inventoryKeySaved = false;
        previousInventoryKey = null;
    }

    /** Mirrors the pilot's mouse look to the remote robot before the camera transform is built. */
    public static void syncCameraToRobot() {
        Minecraft client = Minecraft.getInstance();
        if (!remoteControl || client.player == null || client.level == null) return;
        if (!(client.level.getEntity(remoteRobotId) instanceof dev.silverwall.programmablerobot.entity.RobotEntity robot)) return;

        if (!cameraAlignedForRobot) {
            client.player.setYRot(robot.getYRot());
            client.player.setXRot(robot.getXRot());
            client.player.setYHeadRot(robot.getYHeadRot());
            cameraAlignedForRobot = true;
        }
        float yaw = client.player.getYRot();
        float pitch = client.player.getXRot();
        robot.setYRot(yaw);
        robot.setYHeadRot(yaw);
        robot.setYBodyRot(yaw);
        robot.setXRot(pitch);
        robot.yRotO = yaw;
        robot.xRotO = pitch;
        if (client.getCameraEntity() != robot) client.setCameraEntity(robot);
    }

    public static boolean isPodSession() { return podSession; }
    public static boolean isRemoteControl() { return remoteControl; }
    public static int getRemoteRobotId() { return remoteRobotId; }

    public static void finishTransition(boolean showPodMenu) {
        Minecraft client = Minecraft.getInstance();
        transitionActive = false;
        if (showPodMenu && pendingPodScreen != null) {
            client.setScreenAndShow(pendingPodScreen);
            pendingPodScreen = null;
        } else {
            client.gui.setScreen(null);
            pendingPodScreen = null;
        }
    }
}
