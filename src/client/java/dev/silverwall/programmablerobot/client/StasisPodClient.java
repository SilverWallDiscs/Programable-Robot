package dev.silverwall.programmablerobot.client;

import dev.silverwall.programmablerobot.client.screen.StasisPodScreen;
import dev.silverwall.programmablerobot.client.screen.StasisTransitionScreen;
import dev.silverwall.programmablerobot.menu.RobotMenu;
import dev.silverwall.programmablerobot.menu.StasisContainerMenu;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.network.StasisControlPayload;
import dev.silverwall.programmablerobot.network.StasisPodLinkPayload;
import dev.silverwall.programmablerobot.network.StasisPodOpenPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Pose;

/** Client camera, keyboard routing and the FOV/white-flash neural transition. */
public final class StasisPodClient {
    private static final int FORWARD = 1;
    private static final int BACK = 2;
    private static final int LEFT = 4;
    private static final int RIGHT = 8;
    private static final int JUMP = 16;
    private static final int ATTACK = 32;
    private static final int USE = 64;
    private static final int TRANSITION_TICKS = 24;

    private static boolean podSession;
    private static boolean remoteControl;
    private static boolean transitionActive;
    private static boolean transitionToRobot;
    private static boolean transitionCameraSwitched;
    private static boolean endSessionAfterTransition;
    private static int transitionAge;
    private static int remoteRobotId = -1;
    private static boolean pendingInventoryOpen;
    // The pod occupant keeps these angles while the independent robot camera turns.
    private static float podBodyYaw;
    private static float podBodyPitch;
    private static boolean podBodyRotationSaved;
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
                        remoteControl = true;
                        remoteRobotId = payload.robotEntityId();
                        pendingInventoryOpen = false;
                        startTransition(true, false);
                        client.options.setCameraType(CameraType.FIRST_PERSON);
                        // Keep the pod/player camera until the FOV reaches its white peak.
                        if (client.player != null) client.setCameraEntity(client.player);
                    } else {
                        int previousRobotId = remoteRobotId;
                        remoteControl = false;
                        remoteRobotId = -1;
                        pendingInventoryOpen = false;

                        // "SALIR DE LA CAPSULA" is a direct exit, not a neural
                        // hand-off. Restore the player and close the overlay now:
                        // no FOV stretch, no white flash, and no transition screen.
                        if (!payload.showPodMenu()) {
                            transitionActive = false;
                            transitionAge = 0;
                            transitionCameraSwitched = false;
                            endSessionAfterTransition = false;
                            pendingPodScreen = null;
                            endLocalPodSession(client);
                            client.gui.setScreen(null);
                            return;
                        }

                        startTransition(false, false);
                        // Returning from the robot to the pod keeps the existing
                        // camera transition, because the player remains in-session.
                        if (client.level != null && previousRobotId >= 0) {
                            var source = client.level.getEntity(previousRobotId);
                            if (source != null) client.setCameraEntity(source);
                        }
                    }
                    client.setScreenAndShow(new StasisTransitionScreen(payload.linked(), payload.showPodMenu()));
                }));

        ClientTickEvents.END_CLIENT_TICK.register(StasisPodClient::tick);
    }

    private static void startTransition(boolean toRobot, boolean endSessionAfter) {
        transitionActive = true;
        transitionToRobot = toRobot;
        transitionCameraSwitched = false;
        endSessionAfterTransition = endSessionAfter;
        transitionAge = 0;
    }

    private static void beginLocalPodSession(Minecraft client) {
        if (!podSession) {
            podSession = true;
            if (client.player != null) {
                previousNoPhysics = client.player.noPhysics;
                previousNoGravity = client.player.isNoGravity();
                podBodyYaw = client.player.getYRot();
                podBodyPitch = client.player.getXRot();
                podBodyRotationSaved = true;
                localBodyStateSaved = true;
            }
            if (previousCameraType == null) previousCameraType = client.options.getCameraType();
        }
    }

    private static void endLocalPodSession(Minecraft client) {
        podSession = false;
        remoteControl = false;
        remoteRobotId = -1;
        if (client.player != null) client.setCameraEntity(client.player);
        pendingInventoryOpen = false;
        podBodyRotationSaved = false;
        if (client.player != null && localBodyStateSaved) {
            client.player.noPhysics = previousNoPhysics;
            client.player.setNoGravity(previousNoGravity);
            localBodyStateSaved = false;
        }
        if (previousCameraType != null) {
            client.options.setCameraType(previousCameraType);
            previousCameraType = null;
        }
    }

    private static void tick(Minecraft client) {
        if (!podSession || client.player == null || client.level == null) return;

        // Freeze the real player locally even while the selector or inventory is open.
        client.player.noPhysics = true;
        client.player.setNoGravity(true);
        client.player.setPose(Pose.STANDING);
        client.player.setDeltaMovement(0.0D, 0.0D, 0.0D);

        // Mouse look belongs to the RobotEntity camera. Keep the pilot's rendered
        // body facing the pod's original direction instead of following that look.
        if (remoteControl) lockLocalPodBody(client.player);
        if (remoteControl && (!transitionActive || transitionCameraSwitched)) ensureRobotCamera();

        // The selector is still open while the player is physically in the pod.
        // Outside remote control, E remains the normal Minecraft inventory key.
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

        if (!(client.level.getEntity(remoteRobotId) instanceof RobotEntity cameraRobot)) {
            pendingInventoryOpen = false;
            return;
        }

        boolean openInventory = pendingInventoryOpen;
        pendingInventoryOpen = false;
        // Read the orientation from the actual camera entity. Reading the frozen
        // pilot body here would continuously snap the robot back toward the pod.
        ClientPlayNetworking.send(new StasisControlPayload(remoteRobotId, buttons,
                cameraRobot.getYRot(), cameraRobot.getXRot(), openInventory));
    }

    /**
     * Called at the head of Minecraft.handleKeybinds. It consumes the ordinary
     * inventory mapping only while piloting, so the robot gets E priority without
     * changing or unbinding the player's Minecraft key.
     */
    public static void consumeRemoteInventoryPriority(Minecraft client) {
        if (!remoteControl || client.options == null) return;
        boolean pressed = false;
        while (client.options.keyInventory.consumeClick()) pressed = true;
        if (!pressed || transitionActive || client.player == null) return;

        if (isRemoteMenuOpen(client)) {
            pendingInventoryOpen = false;
            if (client.gui.screen() != null) client.gui.screen().onClose();
            else client.player.closeContainer();
        } else {
            pendingInventoryOpen = true;
        }
    }

    private static boolean isRemoteMenuOpen(Minecraft client) {
        if (client.player == null) return false;
        return (client.player.containerMenu instanceof RobotMenu robotMenu && robotMenu.isRemoteMode())
                || client.player.containerMenu instanceof StasisContainerMenu;
    }

    /** Advances the camera handoff at the exact white peak of the transition. */
    public static void advanceTransition(float progress) {
        if (!transitionActive) return;
        float clamped = Math.max(0.0F, Math.min(1.0F, progress));
        transitionAge = Math.min(TRANSITION_TICKS, Math.round(clamped * TRANSITION_TICKS));
        if (transitionCameraSwitched || clamped < 0.5F) return;

        Minecraft client = Minecraft.getInstance();
        transitionCameraSwitched = true;
        if (transitionToRobot) {
            ensureRobotCamera();
        } else {
            if (client.player != null) client.setCameraEntity(client.player);
            if (previousCameraType != null) client.options.setCameraType(previousCameraType);
        }
    }

    public static float getTransitionProgress(float partialTick) {
        if (!transitionActive) return 0.0F;
        return Math.max(0.0F, Math.min(1.0F,
                (transitionAge + partialTick) / (float) TRANSITION_TICKS));
    }

    /** Add up to 110 degrees to the lens FOV, peaking while the white flash hides the swap. */
    public static float getTransitionFovBoost(float partialTick) {
        float progress = getTransitionProgress(partialTick);
        float envelope = progress <= 0.5F
                ? smoothstep(progress * 2.0F)
                : smoothstep((1.0F - progress) * 2.0F);
        return 110.0F * envelope;
    }

    private static float smoothstep(float value) {
        float t = Math.max(0.0F, Math.min(1.0F, value));
        return t * t * (3.0F - 2.0F * t);
    }

    private static void lockLocalPodBody(net.minecraft.client.player.LocalPlayer player) {
        if (!podBodyRotationSaved) return;
        player.setYRot(podBodyYaw);
        player.setXRot(podBodyPitch);
        player.setYHeadRot(podBodyYaw);
        player.setYBodyRot(podBodyYaw);
        player.yRotO = podBodyYaw;
        player.xRotO = podBodyPitch;
    }

    /**
     * Keep the actual RobotEntity as the camera target without copying rotation
     * to or from the player. Vanilla mouse input now rotates the robot directly.
     */
    public static void ensureRobotCamera() {
        Minecraft client = Minecraft.getInstance();
        if (!remoteControl || client.player == null || client.level == null) return;
        if (transitionActive && !transitionCameraSwitched) return;
        if (!(client.level.getEntity(remoteRobotId) instanceof RobotEntity robot)) return;
        if (client.getCameraEntity() != robot) client.setCameraEntity(robot);
    }

    public static boolean isPodSession() { return podSession; }
    public static boolean isRemoteControl() { return remoteControl; }
    public static boolean isTransitionActive() { return transitionActive; }
    public static int getRemoteRobotId() { return remoteRobotId; }

    public static void finishTransition(boolean showPodMenu) {
        Minecraft client = Minecraft.getInstance();
        advanceTransition(1.0F);
        transitionActive = false;
        if (endSessionAfterTransition) {
            endSessionAfterTransition = false;
            endLocalPodSession(client);
        } else if (showPodMenu && pendingPodScreen != null) {
            client.setScreenAndShow(pendingPodScreen);
            pendingPodScreen = null;
        } else {
            client.gui.setScreen(null);
            pendingPodScreen = null;
        }
        transitionAge = 0;
        transitionCameraSwitched = false;
    }
}
