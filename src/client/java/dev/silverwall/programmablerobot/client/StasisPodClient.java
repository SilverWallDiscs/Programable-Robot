package dev.silverwall.programmablerobot.client;

import dev.silverwall.programmablerobot.block.StasisPodBlock;
import dev.silverwall.programmablerobot.client.screen.StasisPodScreen;
import dev.silverwall.programmablerobot.client.screen.StasisTransitionScreen;
import dev.silverwall.programmablerobot.menu.RobotMenu;
import dev.silverwall.programmablerobot.menu.StasisContainerMenu;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.network.StasisControlPayload;
import dev.silverwall.programmablerobot.network.StasisPodLinkPayload;
import dev.silverwall.programmablerobot.network.StasisPodOpenPayload;
import dev.silverwall.programmablerobot.registry.ModBlocks;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import dev.silverwall.programmablerobot.upgrade.RobotUpgrade;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.player.LocalPlayer;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Client camera, keyboard routing and the FOV/white-flash neural transition. */
public final class StasisPodClient {
    private static final int FORWARD = 1;
    private static final int BACK = 2;
    private static final int LEFT = 4;
    private static final int RIGHT = 8;
    private static final int JUMP = 16;
    private static final int ATTACK = 32;
    private static final int USE = 64;
    private static final int DOWN = 128;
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
    private static StasisPodScreen pendingPodScreen;
    private static CameraType previousCameraType;
    private static boolean previousNoPhysics;
    private static boolean previousNoGravity;
    private static boolean localBodyStateSaved;
    private static BlockPos podPos;
    private static LocalPlayer sessionPlayer;
    private static Pose previousPlayerPose;
    private static final KeyMapping.Category KEY_CATEGORY =
            KeyMapping.Category.register(ProgrammableRobot.id("controls"));
    private static KeyMapping jetpackToggleKey;
    private static final Set<UUID> THERMAL_HIGHLIGHTED = new HashSet<>();

    // Camera yaw/pitch are client-owned while piloting. The camera renderer reads
    // these values independently from the synchronized RobotEntity rotation.
    private static float remoteCameraYaw;
    private static float remoteCameraPitch;
    private static boolean remoteCameraRotationInitialized;
    private static boolean remoteMouseInputLogged;
    private static boolean remoteCameraOverrideLogged;

    private StasisPodClient() {}

    public static void initialize() {
        jetpackToggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.programmable_robot.toggle_jetpack",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_J,
                KEY_CATEGORY
        ));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                client.execute(() -> cleanupLocalSession(client)));

        ClientPlayNetworking.registerGlobalReceiver(StasisPodOpenPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    podPos = payload.pos().immutable();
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
                        remoteCameraRotationInitialized = false;
                        remoteMouseInputLogged = false;
                        remoteCameraOverrideLogged = false;
                        initializeRemoteCameraRotation(client);
                        pendingInventoryOpen = false;
                        startTransition(true, false);
                        client.options.setCameraType(CameraType.FIRST_PERSON);
                        // Keep the pod/player camera until the FOV reaches its white peak.
                        if (client.player != null) client.setCameraEntity(client.player);
                    } else {
                        int previousRobotId = remoteRobotId;
                        remoteControl = false;
                        remoteRobotId = -1;
                        remoteCameraRotationInitialized = false;
                        remoteMouseInputLogged = false;
                        remoteCameraOverrideLogged = false;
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

        ClientTickEvents.START_CLIENT_TICK.register(StasisPodClient::pinPodPlayerRotation);
        ClientTickEvents.END_CLIENT_TICK.register(StasisPodClient::tick);
    }

    private static void tickThermalVisor(Minecraft client) {
        THERMAL_HIGHLIGHTED.clear();
        if (!remoteControl || client.level == null
                || !(client.level.getEntity(remoteRobotId) instanceof RobotEntity robot)
                || (robot.getRobotUpgradeMask() & RobotUpgrade.THERMAL_VISOR.maskBit()) == 0) return;

        double radiusSquared = 32.0D * 32.0D;
        for (LivingEntity entity : client.level.getEntitiesOfClass(
                LivingEntity.class, robot.getBoundingBox().inflate(32.0D),
                candidate -> candidate.isAlive() && candidate != client.player
                        && robot.distanceToSqr(candidate) <= radiusSquared)) {
            if (THERMAL_HIGHLIGHTED.size() >= 128) break;
            THERMAL_HIGHLIGHTED.add(entity.getUUID());
        }
    }

    /** Client-side render predicate used by the entity outline pass. */
    public static boolean shouldThermalHighlight(Entity entity) {
        return entity != null && THERMAL_HIGHLIGHTED.contains(entity.getUUID());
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
                sessionPlayer = client.player;
                previousNoPhysics = client.player.noPhysics;
                previousNoGravity = client.player.isNoGravity();
                previousPlayerPose = client.player.getPose();
                localBodyStateSaved = true;
            }
            if (previousCameraType == null) previousCameraType = client.options.getCameraType();
        }
    }

    /**
     * Pin only the visible body/head pose to the Stasis Pod's forward direction.
     * Do not modify player.yRot: the remote robot owns the operator's camera view.
     * Pitch is kept level so looking up/down with the robot cannot tilt the occupant.
     */
    public static void pinPodPlayerRotation(Minecraft client) {
        if (!podSession || podPos == null || client.player == null || client.level == null
                || !client.level.hasChunkAt(podPos)) return;

        var state = client.level.getBlockState(podPos);
        if (!state.is(ModBlocks.STASIS_POD) || !state.hasProperty(StasisPodBlock.FACING)) return;

        Direction facing = state.getValue(StasisPodBlock.FACING);
        float podYaw = StasisPodBlock.getOccupantYaw(facing);
        var player = client.player;

        player.setYBodyRot(podYaw);
        player.setYHeadRot(podYaw);
        player.yBodyRotO = podYaw;
        player.yHeadRotO = podYaw;

        player.setXRot(0.0F);
        player.xRotO = 0.0F;
    }

    /**
     * Restores every client-owned Stasis Pod override. This method is deliberately
     * safe to call repeatedly and is also used when the play connection disappears.
     */
    private static void cleanupLocalSession(Minecraft client) {
        LocalPlayer body = sessionPlayer != null ? sessionPlayer : client.player;
        if (localBodyStateSaved && body != null) {
            body.noPhysics = previousNoPhysics;
            body.setNoGravity(previousNoGravity);
            if (previousPlayerPose != null) body.setPose(previousPlayerPose);
        }
        if (client.player != null) client.setCameraEntity(client.player);
        if (previousCameraType != null && client.options != null) {
            client.options.setCameraType(previousCameraType);
        }
        if (jetpackToggleKey != null) {
            while (jetpackToggleKey.consumeClick()) { }
        }
        KeyMapping.releaseAll();

        podSession = false;
        remoteControl = false;
        transitionActive = false;
        transitionToRobot = false;
        transitionCameraSwitched = false;
        endSessionAfterTransition = false;
        transitionAge = 0;
        remoteRobotId = -1;
        pendingInventoryOpen = false;
        pendingPodScreen = null;
        previousCameraType = null;
        previousPlayerPose = null;
        previousNoPhysics = false;
        previousNoGravity = false;
        localBodyStateSaved = false;
        sessionPlayer = null;
        podPos = null;
        remoteCameraYaw = 0.0F;
        remoteCameraPitch = 0.0F;
        remoteCameraRotationInitialized = false;
        remoteMouseInputLogged = false;
        remoteCameraOverrideLogged = false;
        THERMAL_HIGHLIGHTED.clear();
    }

    private static void endLocalPodSession(Minecraft client) {
        cleanupLocalSession(client);
    }

    private static void tick(Minecraft client) {
        if (podSession && (client.player == null || client.level == null)) {
            cleanupLocalSession(client);
        }
        tickThermalVisor(client);
        if (!podSession || client.player == null || client.level == null) return;

        // Freeze the real player locally even while the selector or inventory is open.
        client.player.noPhysics = true;
        client.player.setNoGravity(true);
        client.player.setPose(Pose.STANDING);
        client.player.setDeltaMovement(0.0D, 0.0D, 0.0D);
        pinPodPlayerRotation(client);

        // Mouse deltas update independent camera yaw/pitch through StasisPodMouseMixin.
        if (remoteControl && (!transitionActive || transitionCameraSwitched)) ensureRobotCamera();

        // The selector is still open while the player is physically in the pod.
        // Outside remote control, E remains the normal Minecraft inventory key.
        if (!remoteControl && podSession && client.gui.screen() instanceof StasisPodScreen
                && client.options.keyInventory.consumeClick()) {
            client.setScreenAndShow(new InventoryScreen(client.player));
            return;
        }

        boolean toggleJetpack = false;
        if (jetpackToggleKey != null) {
            while (jetpackToggleKey.consumeClick()) {
                if (remoteControl && (!transitionActive || transitionCameraSwitched)) {
                    toggleJetpack = true;
                }
            }
        }

        boolean canSendControl = remoteControl && (!transitionActive || transitionCameraSwitched)
                && client.getCameraEntity() != null;
        if (!canSendControl) {
            pendingInventoryOpen = false;
            return;
        }
        boolean remoteMenuOpen = isRemoteMenuOpen(client);
        int buttons = 0;
        if (!remoteMenuOpen) {
            if (client.options.keyUp.isDown()) buttons |= FORWARD;
            if (client.options.keyDown.isDown()) buttons |= BACK;
            if (client.options.keyLeft.isDown()) buttons |= LEFT;
            if (client.options.keyRight.isDown()) buttons |= RIGHT;
            if (client.options.keyJump.isDown()) buttons |= JUMP;
            if (client.options.keyAttack.isDown()) buttons |= ATTACK;
            if (client.options.keyUse.isDown()) buttons |= USE;
            if (client.options.keyShift.isDown()) buttons |= DOWN;
        }

        if (!(client.level.getEntity(remoteRobotId) instanceof RobotEntity cameraRobot)) {
            pendingInventoryOpen = false;
            return;
        }

        if (!remoteCameraRotationInitialized) {
            initializeRemoteCameraRotation(client);
        }

        boolean openInventory = pendingInventoryOpen;
        pendingInventoryOpen = false;
        // Send the independent camera angles. Entity synchronization may update the
        // robot's render rotation, but it must never snap the operator's camera.
        ClientPlayNetworking.send(new StasisControlPayload(remoteRobotId, buttons,
                remoteCameraYaw, remoteCameraPitch, openInventory, toggleJetpack));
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
        if (transitionCameraSwitched || clamped <= 0.5F) return;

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

    private static boolean initializeRemoteCameraRotation(Minecraft client) {
        if (client.level == null) return false;
        if (!(client.level.getEntity(remoteRobotId) instanceof RobotEntity robot)) return false;
        remoteCameraYaw = robot.getYRot();
        remoteCameraPitch = robot.getXRot();
        remoteCameraRotationInitialized = true;
        return true;
    }

    /**
     * Receives already sensitivity-scaled vanilla mouse deltas. Keep the view
     * orientation in client-owned fields rather than relying on entity sync.
     */
    public static void applyRemoteMouseLook(double deltaYaw, double deltaPitch) {
        Minecraft client = Minecraft.getInstance();
        if (!remoteControl || client.level == null) return;
        if (!(client.level.getEntity(remoteRobotId) instanceof RobotEntity robot)) return;
        if (!remoteCameraRotationInitialized && !initializeRemoteCameraRotation(client)) return;

        // Matches Entity.turn's 0.15-degree scale and vanilla pitch clamp.
        remoteCameraYaw = Mth.wrapDegrees(remoteCameraYaw + (float) deltaYaw * 0.15F);
        remoteCameraPitch = Math.max(-90.0F, Math.min(90.0F, remoteCameraPitch + (float) deltaPitch * 0.15F));

        // Keep the robot's local pose and the values sent to the server in sync.
        // CameraMixin still uses the independent fields below, so server entity
        // interpolation cannot pull the actual view back toward an older rotation.
        robot.setYRot(remoteCameraYaw);
        robot.setYHeadRot(remoteCameraYaw);
        robot.setYBodyRot(remoteCameraYaw);
        robot.setXRot(remoteCameraPitch);

        if (!remoteMouseInputLogged) {
            ProgrammableRobot.LOGGER.info(
                    "[StasisPod] Remote mouse input captured; robotId={}, cameraYaw={}, cameraPitch={}",
                    remoteRobotId, remoteCameraYaw, remoteCameraPitch
            );
            remoteMouseInputLogged = true;
        }
    }

    /** True only after the camera handoff has completed and the remote robot is the view target. */
    public static boolean shouldOverrideRemoteCameraRotation() {
        Minecraft client = Minecraft.getInstance();
        if (!remoteControl || !remoteCameraRotationInitialized || client.level == null) return false;
        if (transitionActive && !transitionCameraSwitched) return false;
        if (!(client.level.getEntity(remoteRobotId) instanceof RobotEntity robot)) return false;
        return client.getCameraEntity() == robot;
    }

    public static float getRemoteCameraYaw() {
        return remoteCameraYaw;
    }

    public static float getRemoteCameraPitch() {
        return remoteCameraPitch;
    }

    /** One log entry proves that Camera.update actually consumed the independent view angles. */
    public static void markRemoteCameraOverrideApplied() {
        if (remoteCameraOverrideLogged) return;
        ProgrammableRobot.LOGGER.info(
                "[StasisPod] Independent camera rotation applied; robotId={}, yaw={}, pitch={}",
                remoteRobotId, remoteCameraYaw, remoteCameraPitch
        );
        remoteCameraOverrideLogged = true;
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

    /** Distance from the controlled robot to the occupied pod, in world blocks. */
    public static double getDistanceToPod(RobotEntity robot) {
        if (podPos == null) return Double.POSITIVE_INFINITY;
        return Math.sqrt(robot.distanceToSqr(
                podPos.getX() + 0.5D,
                podPos.getY() + 0.5D,
                podPos.getZ() + 0.5D
        ));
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
