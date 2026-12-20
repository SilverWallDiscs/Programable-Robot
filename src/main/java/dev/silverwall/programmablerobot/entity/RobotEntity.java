package dev.silverwall.programmablerobot.entity;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.silverwall.programmablerobot.automation.RobotAutomationConfig;
import dev.silverwall.programmablerobot.automation.RobotAutomationManager;
import dev.silverwall.programmablerobot.interaction.RobotAccessPolicy;
import dev.silverwall.programmablerobot.automation.RobotFleetCoordinator;
import dev.silverwall.programmablerobot.automation.RobotAutomationState;
import dev.silverwall.programmablerobot.registry.ModBlocks;
import dev.silverwall.programmablerobot.registry.ModItems;
import dev.silverwall.programmablerobot.registry.ModSounds;
import dev.silverwall.programmablerobot.upgrade.RobotUpgrade;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.particles.ParticleTypes;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Collections;
import java.util.WeakHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

public final class RobotEntity extends PathfinderMob {
    private static final EntityDataAccessor<Boolean> DATA_MINING =
            SynchedEntityData.defineId(RobotEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_WALKING =
            SynchedEntityData.defineId(RobotEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_JUMPING =
            SynchedEntityData.defineId(RobotEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_ACTION_TICKS =
            SynchedEntityData.defineId(RobotEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_WALK_ANIMATION_TICKS =
            SynchedEntityData.defineId(RobotEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_SITTING =
            SynchedEntityData.defineId(RobotEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_DANCING =
            SynchedEntityData.defineId(RobotEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_CHARGING =
            SynchedEntityData.defineId(RobotEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_BATTERY =
            SynchedEntityData.defineId(RobotEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_UPGRADE_MASK =
            SynchedEntityData.defineId(RobotEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> DATA_ROBOT_COLOR =
            SynchedEntityData.defineId(RobotEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> DATA_JETPACK =
            SynchedEntityData.defineId(RobotEntity.class, EntityDataSerializers.BOOLEAN);

    public static final String DEFAULT_ROBOT_COLOR = "light_blue";
    private static final Set<String> ROBOT_COLORS = Set.of(
            "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
            "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"
    );

    private enum Action {
        NONE,
        WALK,
        JUMP,
        MINE,
        VERTICAL
    }

    private String mainPy = """
            print("Robot online")
            """;
    private String logs = "Robot log started.\n";
    private volatile boolean running;
    private String runtimeMessage = "IDLE";
    private final NonNullList<ItemStack> inventory = NonNullList.withSize(27, ItemStack.EMPTY);
    // Reserved equipment sockets for future robot upgrade modules.
    private final NonNullList<ItemStack> upgrades = NonNullList.withSize(6, ItemStack.EMPTY);
    private final Map<String, String> programFiles = new LinkedHashMap<>();
    private final LinkedHashSet<String> programDirectories = new LinkedHashSet<>();
    private int computerLinkScanTicks;
    private int chunkAnchorScanTicks;
    private final Set<Long> registeredAnchorChunks = new HashSet<>();
    private final Set<Long> ownedAnchorChunks = new HashSet<>();
    private static final Gson GSON = new Gson();
    private static final Type PROGRAM_FILES_TYPE =
            new TypeToken<LinkedHashMap<String, String>>() {}.getType();
    private static final Type PROGRAM_DIRECTORIES_TYPE =
            new TypeToken<LinkedHashSet<String>>() {}.getType();
    private static final Map<ServerLevel, Map<Long, AnchorChunkRef>> ANCHOR_CHUNK_REFERENCES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final class AnchorChunkRef {
        private int references = 1;
        private final boolean forcedByRobot;
        private AnchorChunkRef(boolean forcedByRobot) { this.forcedByRobot = forcedByRobot; }
    }
    private BlockPos linkedComputerPos;
    private int battery = 100;
    private RobotAutomationState automationState = new RobotAutomationState();
    private UUID robotMenuOwner;
    private UUID robotPickupOwner;
    private UUID robotOwner;
    private UUID robotRemoteController;
    private int batteryDrainTicks;
    private int chargeTicks;
    private int voiceTicks = 400;
    private int danceDurationTicks;
    private boolean wandering;
    private int wanderRemainingTicks = -1;
    private int wanderDecisionTicks;
    private int robotAttackCreditTicks;
    private float remoteForward;
    private float remoteStrafe;
    private boolean remoteJump;
    private boolean remoteDown;
    private boolean remoteJumpWasDown;
    private boolean jetpackEnabled;
    private int remoteInputTicks;
    private int remoteActionTicks;

    // The robot uses a small, explicit physics step so Python actions can wait
    // for visible movement while vanilla collision shapes still stop it.
    private Action action = Action.NONE;
    private CompletableFuture<Boolean> actionFuture;
    private Direction actionDirection;
    private double targetX;
    private double targetY;
    private double targetZ;
    private double verticalVelocity;
    private double jumpDistance;
    private int actionTicks;
    private boolean actionBlocked;
    // Keep the walk clip alive briefly between adjacent Python move() calls so
    // one-block steps form a continuous walk instead of restarting every call.
    private int walkAnimationGraceTicks;
    private static final int WALK_ANIMATION_GRACE_TICKS = 4;
    private BlockPos miningTarget;
    private float miningProgress;
    private float miningProgressPerTick;
    private int lastMiningStage = -1;
    private BooleanSupplier miningFinisher;

    public RobotEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setNoAi(true);
        setNoGravity(true);
        setPersistenceRequired();
        programDirectories.addAll(List.of("modules", "config", "logs"));
        programFiles.put("main.py", mainPy);
        programFiles.put(RobotAutomationConfig.FILE_PATH, RobotAutomationConfig.DEFAULT_JSON);
        setRobotName(createGeneratedRobotName());
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.0D);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_MINING, false);
        builder.define(DATA_WALKING, false);
        builder.define(DATA_JUMPING, false);
        builder.define(DATA_ACTION_TICKS, 0);
        builder.define(DATA_WALK_ANIMATION_TICKS, 0);
        builder.define(DATA_SITTING, false);
        builder.define(DATA_DANCING, false);
        builder.define(DATA_CHARGING, false);
        builder.define(DATA_BATTERY, 100);
        builder.define(DATA_UPGRADE_MASK, 0);
        builder.define(DATA_ROBOT_COLOR, DEFAULT_ROBOT_COLOR);
        builder.define(DATA_JETPACK, false);
    }

    @Override
    protected void registerGoals() {
        // Robot movement is controlled exclusively by its Python program.
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            if (getEntityData().get(DATA_JETPACK) && tickCount % 2 == 0) {
                level().addParticle(ParticleTypes.SOUL_FIRE_FLAME,
                        getX() - 0.12D, getY() + 0.08D, getZ(),
                        0.0D, -0.025D, 0.0D);
                level().addParticle(ParticleTypes.SOUL_FIRE_FLAME,
                        getX() + 0.12D, getY() + 0.08D, getZ(),
                        0.0D, -0.025D, 0.0D);
            }
        } else {
            tickPowerSystem();
            tickPose();
            tickWander();
            tickVoice();
            if (robotAttackCreditTicks > 0) robotAttackCreditTicks--;
            // Vanilla AI and gravity are disabled; this controlled step keeps
            // the entity server-authoritative and applies gravity every tick.
            setDeltaMovement(Vec3.ZERO);
            if (robotRemoteController != null && action != Action.MINE) {
                tickRemoteControlMovement();
            } else if (action == Action.NONE) {
                moveWithGravity(0.0D, 0.0D);
                tickWalkAnimationGrace();
            } else {
                tickAction();
            }
            pickupNearbyItems();
            if (++chunkAnchorScanTicks >= 20) {
                chunkAnchorScanTicks = 0;
                syncChunkAnchor();
            }
            if (++computerLinkScanTicks >= 5) {
                computerLinkScanTicks = 0;
                updateComputerLink();
            }
            RobotFleetCoordinator.tick(this);
            RobotAutomationManager.tick(this);
        }
    }

    /** Applies held WASD input continuously on the authoritative server tick. */
    public void setRemoteControlInput(float forward, float strafe, boolean jump) {
        setRemoteControlInput(forward, strafe, jump, false);
    }

    public void setRemoteControlInput(float forward, float strafe, boolean jump, boolean down) {
        if (level().isClientSide() || running || robotRemoteController == null) return;
        remoteForward = Math.max(-1.0F, Math.min(1.0F, forward));
        remoteStrafe = Math.max(-1.0F, Math.min(1.0F, strafe));
        remoteJump = jump;
        remoteDown = down;
        remoteInputTicks = 4;
    }

    private void tickRemoteControlMovement() {
        if (remoteInputTicks > 0) {
            remoteInputTicks--;
        } else {
            remoteForward = 0.0F;
            remoteStrafe = 0.0F;
            remoteJump = false;
            remoteDown = false;
        }

        getEntityData().set(DATA_SITTING, false);
        getEntityData().set(DATA_DANCING, false);
        danceDurationTicks = 0;

        // Minecraft yaw zero faces south (+Z); strafe-left points east (+X).
        double yaw = Math.toRadians(getYRot());
        double dx = -Math.sin(yaw) * remoteForward + Math.cos(yaw) * remoteStrafe;
        double dz = Math.cos(yaw) * remoteForward + Math.sin(yaw) * remoteStrafe;
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length > 1.0D) {
            dx /= length;
            dz /= length;
        }

        if (length > 0.01D) {
            if (!getEntityData().get(DATA_WALKING)) {
                getEntityData().set(DATA_WALK_ANIMATION_TICKS, 0);
            }
            getEntityData().set(DATA_WALKING, true);
            advanceWalkAnimation();
            walkAnimationGraceTicks = 0;
        } else {
            getEntityData().set(DATA_WALKING, false);
        }

        if (jetpackEnabled && battery > 1) {
            verticalVelocity = remoteJump ? 0.13D : (remoteDown ? -0.13D : 0.0D);
        } else if (remoteJump && !remoteJumpWasDown && onGround()) {
            verticalVelocity = 0.42D;
            remoteActionTicks = 0;
        }
        remoteJumpWasDown = remoteJump;

        if (!onGround() || verticalVelocity > 0.0D) {
            getEntityData().set(DATA_JUMPING, true);
            getEntityData().set(DATA_ACTION_TICKS, ++remoteActionTicks);
        } else {
            getEntityData().set(DATA_JUMPING, false);
            remoteActionTicks = 0;
            getEntityData().set(DATA_ACTION_TICKS, 0);
        }
        double movementMultiplier = hasUpgrade(RobotUpgrade.TURBO_SERVOS) ? 1.5D : 1.0D;
        moveWithGravity(dx * 0.13D * movementMultiplier, dz * 0.13D * movementMultiplier);
    }

    private void moveWithGravity(double dx, double dz) {
        if (jetpackEnabled && battery > 1) {
            // Active jetpack holds altitude unless an explicit vertical input is held.
        } else if (onGround() && verticalVelocity <= 0.0D) {
            // A tiny downward probe keeps ground contact accurate at ledges.
            verticalVelocity = -0.08D;
        } else if (!onGround()) {
            verticalVelocity = Math.max(-0.78D, verticalVelocity - 0.08D);
        }

        double requestedY = verticalVelocity;
        double beforeY = getY();
        move(MoverType.SELF, new Vec3(dx, requestedY, dz));
        double actualY = getY() - beforeY;

        if (Math.abs(actualY - requestedY) > 1.0E-4D || onGround()) {
            verticalVelocity = 0.0D;
        }
        setDeltaMovement(Vec3.ZERO);
    }

    private void tickAction() {
        actionTicks++;
        getEntityData().set(DATA_ACTION_TICKS, actionTicks);
        if (action == Action.WALK) advanceWalkAnimation();
        switch (action) {
            case WALK -> tickWalk();
            case JUMP -> tickJump();
            case MINE -> tickMine();
            case VERTICAL -> tickVertical();
            case NONE -> moveWithGravity(0.0D, 0.0D);
        }
    }

    private void tickWalk() {
        double dx = targetX - getX();
        double dz = targetZ - getZ();
        double remaining = Math.sqrt(dx * dx + dz * dz);
        if (remaining <= 0.015D) {
            finishAction(true);
            return;
        }
        if (actionTicks > (hasUpgrade(RobotUpgrade.TURBO_SERVOS) ? 30 : 40)) {
            finishAction(false);
            return;
        }

        double step = Math.min(hasUpgrade(RobotUpgrade.TURBO_SERVOS) ? 0.24D : 0.16D, remaining);
        double requestedX = dx / remaining * step;
        double requestedZ = dz / remaining * step;
        double beforeX = getX();
        double beforeZ = getZ();
        moveWithGravity(requestedX, requestedZ);

        double movedX = getX() - beforeX;
        double movedZ = getZ() - beforeZ;
        double moved = Math.sqrt(movedX * movedX + movedZ * movedZ);
        if (moved < step * 0.25D) {
            finishAction(false);
            return;
        }

        double leftX = targetX - getX();
        double leftZ = targetZ - getZ();
        if (Math.sqrt(leftX * leftX + leftZ * leftZ) <= 0.015D) {
            finishAction(true);
        }
    }

    private void tickJump() {
        if (actionTicks > 50) {
            finishAction(false);
            return;
        }

        double dx = 0.0D;
        double dz = 0.0D;
        if (actionDirection != null && jumpDistance < 1.0D) {
            double step = Math.min(0.10D, 1.0D - jumpDistance);
            dx = actionDirection.getStepX() * step;
            dz = actionDirection.getStepZ() * step;
        }

        double beforeX = getX();
        double beforeZ = getZ();
        moveWithGravity(dx, dz);

        double movedX = getX() - beforeX;
        double movedZ = getZ() - beforeZ;
        double horizontalMoved = Math.sqrt(movedX * movedX + movedZ * movedZ);
        if (dx != 0.0D || dz != 0.0D) {
            jumpDistance += horizontalMoved;
            if (horizontalMoved < Math.sqrt(dx * dx + dz * dz) * 0.25D) {
                actionBlocked = true;
            }
        }

        // A jump is complete only after the robot has landed again.
        if (actionTicks > 2 && onGround() && verticalVelocity <= 0.0D) {
            finishAction(!actionBlocked);
        }
    }

    private void tickVertical() {
        if (!jetpackEnabled || battery <= 1 || actionTicks > 40) {
            finishAction(false);
            return;
        }
        double remaining = targetY - getY();
        if (Math.abs(remaining) <= 0.015D) {
            finishAction(true);
            return;
        }
        double step = Math.copySign(Math.min(0.10D, Math.abs(remaining)), remaining);
        double beforeY = getY();
        move(MoverType.SELF, new Vec3(0.0D, step, 0.0D));
        double moved = getY() - beforeY;
        if (Math.abs(moved - step) > 1.0E-4D) {
            verticalVelocity = 0.0D;
            finishAction(false);
            return;
        }
        getEntityData().set(DATA_JUMPING, true);
        if (Math.abs(targetY - getY()) <= 0.015D) finishAction(true);
    }

    private void tickMine() {
        if (!(level() instanceof ServerLevel serverLevel) || miningTarget == null ||
                level().getBlockState(miningTarget).isAir()) {
            finishAction(false);
            return;
        }

        moveWithGravity(0.0D, 0.0D);
        miningProgress = Math.min(1.0F, miningProgress + miningProgressPerTick * getMiningSpeedMultiplier());
        int stage = Math.min(9, (int) (miningProgress * 10.0F));
        if (stage != lastMiningStage) {
            serverLevel.destroyBlockProgress(getId(), miningTarget, stage);
            lastMiningStage = stage;
        }

        if (miningProgress >= 1.0F) {
            boolean broken = false;
            try {
                broken = miningFinisher != null && miningFinisher.getAsBoolean();
            } catch (RuntimeException exception) {
                broken = false;
            }
            finishAction(broken);
        }
    }

    private CompletableFuture<Boolean> beginAction(Action next) {
        if (action != Action.NONE || isRemoved() || level().isClientSide() || battery <= 1) {
            return CompletableFuture.completedFuture(false);
        }
        getEntityData().set(DATA_SITTING, false);
        getEntityData().set(DATA_DANCING, false);
        danceDurationTicks = 0;
        action = next;
        actionTicks = 0;
        actionBlocked = false;
        getEntityData().set(DATA_ACTION_TICKS, 0);
        if (next == Action.WALK) {
            // DATA_WALKING stays true during the short inter-step grace period.
            // Only reset the clip when the robot really returned to idle.
            if (!getEntityData().get(DATA_WALKING)) {
                getEntityData().set(DATA_WALK_ANIMATION_TICKS, 0);
            }
            walkAnimationGraceTicks = 0;
            getEntityData().set(DATA_WALKING, true);
        } else {
            walkAnimationGraceTicks = 0;
            getEntityData().set(DATA_WALKING, false);
        }
        getEntityData().set(DATA_JUMPING, next == Action.JUMP);
        getEntityData().set(DATA_MINING, next == Action.MINE);
        actionFuture = new CompletableFuture<>();
        return actionFuture;
    }

    public CompletableFuture<Boolean> beginWalk(Direction direction) {
        return beginWalk(direction, false);
    }

    public CompletableFuture<Boolean> beginWalkForce(Direction direction) {
        return beginWalk(direction, true);
    }

    private CompletableFuture<Boolean> beginWalk(Direction direction, boolean force) {
        if (direction == null || !direction.getAxis().isHorizontal()) {
            return CompletableFuture.completedFuture(false);
        }
        Vec3 destination = position().add(direction.getStepX(), 0.0D, direction.getStepZ());
        if (!force && !level().noCollision(this, getBoundingBox().move(
                direction.getStepX(), 0.0D, direction.getStepZ()))) {
            return CompletableFuture.completedFuture(false);
        }

        CompletableFuture<Boolean> future = beginAction(Action.WALK);
        if (future.isDone()) return future;
        actionDirection = direction;
        targetX = destination.x;
        targetZ = destination.z;
        return future;
    }

    /**
     * Attempts to center the robot horizontally on the block directly below it.
     * Movement respects the robot's collision box and never teleports through walls.
     */
    public boolean fixPosition() {
        if (level().isClientSide() || isRemoved() || action != Action.NONE || !onGround()) {
            return false;
        }

        BlockPos supportPos = BlockPos.containing(getX(), getY() - 1.0E-3D, getZ());
        double targetX = supportPos.getX() + 0.5D;
        double targetZ = supportPos.getZ() + 0.5D;
        double dx = targetX - getX();
        double dz = targetZ - getZ();

        if (Math.abs(dx) < 1.0E-4D && Math.abs(dz) < 1.0E-4D) {
            return true;
        }

        AABB destination = getBoundingBox().move(dx, 0.0D, dz);
        if (!level().noCollision(this, destination)) {
            return false;
        }

        move(MoverType.SELF, new Vec3(dx, 0.0D, dz));
        setDeltaMovement(Vec3.ZERO);
        walkAnimationGraceTicks = 0;
        getEntityData().set(DATA_WALKING, false);

        return Math.abs(getX() - targetX) <= 0.025D &&
                Math.abs(getZ() - targetZ) <= 0.025D;
    }

    public CompletableFuture<Boolean> beginJump(Direction direction) {
        if (direction != null && !direction.getAxis().isHorizontal()) {
            return CompletableFuture.completedFuture(false);
        }
        if (!onGround()) return CompletableFuture.completedFuture(false);

        CompletableFuture<Boolean> future = beginAction(Action.JUMP);
        if (future.isDone()) return future;
        actionDirection = direction;
        jumpDistance = 0.0D;
        verticalVelocity = 0.42D;
        return future;
    }

    public CompletableFuture<Boolean> beginMining(
            BlockPos target, float progressPerTick, BooleanSupplier finisher) {
        if (target == null || progressPerTick <= 0.0F || finisher == null) {
            return CompletableFuture.completedFuture(false);
        }
        CompletableFuture<Boolean> future = beginAction(Action.MINE);
        if (future.isDone()) return future;
        miningTarget = target.immutable();
        getEntityData().set(DATA_MINING, true);
        miningProgress = 0.0F;
        miningProgressPerTick = progressPerTick;
        lastMiningStage = -1;
        miningFinisher = finisher;
        return future;
    }

    public void cancelRobotAction() {
        if (action != Action.NONE) finishAction(false);
    }

    private void finishAction(boolean success) {
        boolean finishedWalking = action == Action.WALK;
        getEntityData().set(DATA_MINING, false);
        // Do not cut the walk clip at the end of each move() call. Leave a tiny
        // grace period for the Python worker to queue its next adjacent move.
        if (finishedWalking) {
            walkAnimationGraceTicks = WALK_ANIMATION_GRACE_TICKS;
            getEntityData().set(DATA_WALKING, true);
        } else {
            walkAnimationGraceTicks = 0;
            getEntityData().set(DATA_WALKING, false);
        }
        getEntityData().set(DATA_JUMPING, false);
        getEntityData().set(DATA_ACTION_TICKS, 0);

        if (action == Action.MINE && miningTarget != null &&
                level() instanceof ServerLevel serverLevel) {
            serverLevel.destroyBlockProgress(getId(), miningTarget, -1);
        }

        action = Action.NONE;
        actionDirection = null;
        miningTarget = null;
        miningFinisher = null;
        miningProgress = 0.0F;
        miningProgressPerTick = 0.0F;
        jumpDistance = 0.0D;
        setDeltaMovement(Vec3.ZERO);

        CompletableFuture<Boolean> completed = actionFuture;
        actionFuture = null;
        if (completed != null) completed.complete(success);
    }

    public boolean isMining() {
        return getEntityData().get(DATA_MINING);
    }

    public int getBatteryLevel() {
        return getEntityData().get(DATA_BATTERY);
    }

    public boolean isJetpackEnabled() {
        return getEntityData().get(DATA_JETPACK);
    }

    public boolean setJetpackEnabled(boolean enabled) {
        if (level().isClientSide()) return false;
        if (enabled && (!hasUpgrade(RobotUpgrade.JETPACK) || battery <= 1)) {
            appendLog("[JETPACK] Mini jetpack upgrade required and battery must be above 1%.");
            return false;
        }
        jetpackEnabled = enabled;
        getEntityData().set(DATA_JETPACK, enabled);
        if (!enabled) {
            remoteDown = false;
            if (!onGround() && verticalVelocity == 0.0D) verticalVelocity = -0.08D;
        }
        appendLog(enabled ? "[JETPACK] Activated." : "[JETPACK] Deactivated.");
        return true;
    }

    public CompletableFuture<Boolean> beginVerticalMove(int direction) {
        if ((direction != -1 && direction != 1) || !jetpackEnabled || battery <= 1) {
            return CompletableFuture.completedFuture(false);
        }
        CompletableFuture<Boolean> future = beginAction(Action.VERTICAL);
        if (future.isDone()) return future;
        targetY = getY() + direction;
        return future;
    }

    public boolean hasUpgrade(RobotUpgrade upgrade) {
        if (upgrade == null) return false;
        // The server owns the six ItemStack sockets; clients use the synchronized mask.
        return level().isClientSide()
                ? (getRobotUpgradeMask() & upgrade.maskBit()) != 0
                : RobotUpgrade.hasUpgrade(upgrades, upgrade);
    }

    public int getBatteryCapacity() {
        return hasUpgrade(RobotUpgrade.EXTENDED_BATTERY) ? 250 : 100;
    }

    public UUID getRobotOwner() {
        return robotOwner;
    }

    public void setRobotOwner(UUID owner) {
        if (!level().isClientSide()) robotOwner = owner;
    }

    public boolean canBeAccessedBy(UUID playerId) {
        return RobotAccessPolicy.canAccess(
                hasUpgrade(RobotUpgrade.SECURITY_LOCK), robotOwner, playerId);
    }

    public float getMiningSpeedMultiplier() {
        return hasUpgrade(RobotUpgrade.TURBO_SERVOS) ? 1.5F : 1.0F;
    }

    private void syncBatteryData() {
        if (!level().isClientSide() && getEntityData().get(DATA_BATTERY) != battery) {
            getEntityData().set(DATA_BATTERY, battery);
        }
    }

    public void setBatteryLevel(int value) {
        battery = Math.max(1, Math.min(getBatteryCapacity(), value));
        batteryDrainTicks = 0;
        chargeTicks = 0;
        syncBatteryData();
    }

    public boolean isCharging() {
        return getEntityData().get(DATA_CHARGING);
    }

    public boolean isSitting() {
        return getEntityData().get(DATA_SITTING);
    }

    public boolean isDancing() {
        return getEntityData().get(DATA_DANCING);
    }

    public void startSitting() {
        if (action != Action.NONE || isRemoved()) return;
        getEntityData().set(DATA_DANCING, false);
        getEntityData().set(DATA_SITTING, true);
        danceDurationTicks = 0;
    }

    public void startDancing() {
        if (action != Action.NONE || isRemoved()) return;
        getEntityData().set(DATA_SITTING, false);
        getEntityData().set(DATA_DANCING, true);
        danceDurationTicks = 100;
    }

    public void setWandering(boolean enabled, int durationTicks) {
        wandering = enabled;
        wanderRemainingTicks = enabled ? durationTicks : 0;
        wanderDecisionTicks = 0;
        if (!enabled) {
            getEntityData().set(DATA_SITTING, false);
            getEntityData().set(DATA_DANCING, false);
        }
        appendLog(enabled ? "[AI] Autonomous wandering enabled." : "[AI] Autonomous wandering stopped.");
    }

    private void tickPowerSystem() {
        // A 1-pixel pad raises the robot only 1/16 block, so blockPosition()
        // normally points at the pad. The below fallback supports old worlds.
        BlockPos feetPos = blockPosition();
        BlockPos station = level().getBlockState(feetPos).is(ModBlocks.CHARGING_STATION)
                ? feetPos : feetPos.below();
        int capacity = getBatteryCapacity();
        boolean poweredStation = onGround() && battery < capacity
                && level().getBlockState(station).is(ModBlocks.CHARGING_STATION)
                && !level().hasNeighborSignal(station);
        boolean solarCharging = !poweredStation && hasUpgrade(RobotUpgrade.SOLAR_PANEL)
                && battery < capacity && level().canSeeSky(blockPosition())
                && level().getBrightness(LightLayer.SKY, blockPosition()) > 8;
        boolean wasCharging = getEntityData().get(DATA_CHARGING);
        getEntityData().set(DATA_CHARGING, poweredStation || solarCharging);

        if (poweredStation) {
            if (!wasCharging) {
                playRobotSound(ModSounds.CHARGING, 0.8F, 1.0F);
                appendLog("[POWER] Charging started. Battery " + battery + "/" + capacity + ".");
            }
            batteryDrainTicks = 0;
            if (++chargeTicks >= 20) {
                chargeTicks = 0;
                battery = Math.min(capacity, battery + 1);
                if (battery == capacity || battery % 10 == 0) appendLog("[BATTERY] " + battery + "/" + capacity);
            }
        } else if (solarCharging) {
            if (!wasCharging) appendLog("[SOLAR] Solar charging started.");
            batteryDrainTicks = 0;
            if (++chargeTicks >= 1200) {
                chargeTicks = 0;
                battery = Math.min(capacity, battery + 1);
                appendLog("[SOLAR] Battery " + battery + "/" + capacity);
            }
        } else {
            chargeTicks = 0;
            if (wasCharging) appendLog("[POWER] Charging stopped. Battery " + battery + "/" + capacity + ".");
            if ((running || action != Action.NONE || robotRemoteController != null || jetpackEnabled)
                    && battery > 1 && ++batteryDrainTicks >= (jetpackEnabled ? 100
                        : (hasUpgrade(RobotUpgrade.TURBO_SERVOS) ? 600 : 1200))) {
                batteryDrainTicks = 0;
                battery--;
                if (battery % 10 == 0) appendLog("[BATTERY] " + battery + "/" + capacity);
                if (battery == 1) {
                    appendLog("[POWER] Battery critically low. Recharge at a charging station.");
                    if (jetpackEnabled) setJetpackEnabled(false);
                    cancelRobotAction();
                }
            }
        }
        if (battery > capacity) battery = capacity;
        syncBatteryData();
    }

    private void tickPose() {
        if (isDancing() && danceDurationTicks > 0 && --danceDurationTicks <= 0) {
            getEntityData().set(DATA_DANCING, false);
        }
    }

    private void tickWander() {
        if (!wandering) return;
        if (wanderRemainingTicks > 0 && --wanderRemainingTicks <= 0) {
            setWandering(false, 0);
            return;
        }
        if (action != Action.NONE || isCharging() || battery <= 1) return;
        if (++wanderDecisionTicks < 100) return;
        wanderDecisionTicks = 0;
        Direction[] directions = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        int choice = ThreadLocalRandom.current().nextInt(5);
        if (choice == 0) {
            Direction direction = directions[ThreadLocalRandom.current().nextInt(directions.length)];
            setYRot(direction.toYRot());
            setYHeadRot(direction.toYRot());
            setYBodyRot(direction.toYRot());
            beginWalk(direction);
        } else if (choice == 1) {
            startSitting();
        } else if (choice == 2) {
            startDancing();
        } else if (choice == 3) {
            getEntityData().set(DATA_SITTING, false);
            getEntityData().set(DATA_DANCING, false);
        } else {
            Direction direction = directions[ThreadLocalRandom.current().nextInt(directions.length)];
            setYRot(direction.toYRot());
            setYHeadRot(direction.toYRot());
            setYBodyRot(direction.toYRot());
        }
    }

    private void tickVoice() {
        if (action != Action.NONE || isDancing() || isCharging() || isRemoved()) return;
        if (--voiceTicks > 0) return;
        voiceTicks = ThreadLocalRandom.current().nextInt(360, 900);
        SoundEvent[] voices = {ModSounds.VOICE_1, ModSounds.VOICE_2, ModSounds.VOICE_3};
        playRobotSound(voices[ThreadLocalRandom.current().nextInt(voices.length)],
                0.55F, ThreadLocalRandom.current().nextFloat(0.92F, 1.08F));
    }

    public void playTaskCompleted() {
        if (level() instanceof ServerLevel serverLevel) {
            serverLevel.getServer().execute(() -> {
                if (!isRemoved()) playRobotSound(ModSounds.COMPLETED_TASK, 0.8F, 1.0F);
            });
        }
    }

    public void playTaskError() {
        if (level() instanceof ServerLevel serverLevel) {
            serverLevel.getServer().execute(() -> {
                if (!isRemoved()) playRobotSound(ModSounds.TASK_ERROR, 0.8F, 1.0F);
            });
        }
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource damageSource) {
        return switch (ThreadLocalRandom.current().nextInt(3)) {
            case 0 -> ModSounds.ROBOT_HURT_1;
            case 1 -> ModSounds.ROBOT_HURT_2;
            default -> ModSounds.ROBOT_HURT_3;
        };
    }

    private void playRobotSound(SoundEvent sound, float volume, float pitch) {
        if (!level().isClientSide()) {
            level().playSound(null, blockPosition(), sound, SoundSource.NEUTRAL, volume, pitch);
        }
    }

    public void markRobotAttackCredit() {
        robotAttackCreditTicks = 2;
    }

    public boolean isWalking() {
        return getEntityData().get(DATA_WALKING);
    }

    public boolean isJumping() {
        return getEntityData().get(DATA_JUMPING);
    }

    public int getActionAnimationTicks() {
        return getEntityData().get(DATA_ACTION_TICKS);
    }

    public int getWalkAnimationTicks() {
        return getEntityData().get(DATA_WALK_ANIMATION_TICKS);
    }

    private void advanceWalkAnimation() {
        getEntityData().set(DATA_WALK_ANIMATION_TICKS,
                getEntityData().get(DATA_WALK_ANIMATION_TICKS) + 1);
    }

    private void tickWalkAnimationGrace() {
        if (!getEntityData().get(DATA_WALKING)) return;
        if (walkAnimationGraceTicks > 0) {
            advanceWalkAnimation();
            walkAnimationGraceTicks--;
        }
        if (walkAnimationGraceTicks <= 0) {
            getEntityData().set(DATA_WALKING, false);
        }
    }

    private void pickupNearbyItems() {
        double pickupRadius = hasUpgrade(RobotUpgrade.MAGNET) ? 3.0D : 0.65D;
        for (ItemEntity itemEntity : level().getEntitiesOfClass(
                ItemEntity.class, getBoundingBox().inflate(pickupRadius))) {
            if (!itemEntity.isAlive() || itemEntity.getItem().isEmpty() || itemEntity.hasPickUpDelay()) continue;
            ItemStack offered = itemEntity.getItem();

            for (int slot = 0; slot < inventory.size() && !offered.isEmpty(); slot++) {
                ItemStack stored = inventory.get(slot);
                if (stored.isEmpty()) {
                    inventory.set(slot, offered.copy());
                    offered.setCount(0);
                    break;
                }
                if (ItemStack.isSameItemSameComponents(stored, offered) &&
                        stored.getCount() < stored.getMaxStackSize()) {
                    int amount = Math.min(offered.getCount(), stored.getMaxStackSize() - stored.getCount());
                    stored.grow(amount);
                    offered.shrink(amount);
                }
            }

            itemEntity.setItem(offered);
            if (offered.isEmpty()) itemEntity.discard();
        }
    }

    public String getMainPy() {
        return mainPy;
    }

    public synchronized void setMainPy(String source) {
        mainPy = source == null ? "" : source.substring(0, Math.min(source.length(), 32_768));
        programFiles.put("main.py", mainPy);
    }

    public synchronized void setProgramFiles(Map<String, String> source) {
        programFiles.clear();
        programDirectories.clear();
        programDirectories.addAll(List.of("modules", "config", "logs"));
        if (source != null) {
            int total = 0;
            for (Map.Entry<String, String> entry : source.entrySet()) {
                String rawPath = entry.getKey();
                String value = entry.getValue();
                if (rawPath == null || value == null) continue;
                String path = normalizeProgramPath(rawPath);
                int maxLength = path != null && path.endsWith(".rflow") ? 1_048_576 : 32_768;
                if (path == null || value.length() > maxLength
                        || path.equals("info.txt") || path.equals("logs/latest.log")) continue;
                if (programFiles.size() >= 64 || total + value.length() > 2_097_152) break;
                programFiles.put(path, value);
                addParentDirectories(path);
                total += value.length();
            }
        }
        mainPy = programFiles.getOrDefault("main.py", mainPy);
        programFiles.put("main.py", mainPy);
        programFiles.putIfAbsent(RobotAutomationConfig.FILE_PATH, RobotAutomationConfig.DEFAULT_JSON);
    }

    public synchronized Map<String, String> getProgramFiles() {
        Map<String, String> result = new LinkedHashMap<>(programFiles);
        result.put("logs/latest.log", logs);
        return result;
    }

    public synchronized Set<String> getProgramDirectories() {
        return new LinkedHashSet<>(programDirectories);
    }

    public synchronized void setProgramDirectories(Set<String> source) {
        programDirectories.clear();
        programDirectories.addAll(List.of("modules", "config", "logs"));
        if (source != null) {
            for (String raw : source) {
                String path = normalizeDirectoryPath(raw);
                if (path != null && !path.equals("robot") && programDirectories.size() < 64) {
                    programDirectories.add(path);
                    addParentDirectories(path);
                }
            }
        }
        for (String path : programFiles.keySet()) addParentDirectories(path);
    }

    public synchronized String getProgramFile(String rawPath) {
        String path = normalizeProgramPath(rawPath);
        if (path == null) return null;
        if (path.equals("logs/latest.log")) return logs;
        if (path.equals("main.py")) return mainPy;
        return programFiles.get(path);
    }

    public synchronized boolean saveProgramFile(String rawPath, String value) {
        String path = normalizeProgramPath(rawPath);
        int maxLength = path != null && path.endsWith(".rflow") ? 1_048_576 : 32_768;
        if (path == null || path.equals("logs/latest.log") || value == null ||
                value.length() > maxLength) return false;
        int total = getProgramFiles().values().stream().mapToInt(String::length).sum();
        String old = programFiles.get(path);
        total -= old == null ? 0 : old.length();
        if (total + value.length() > 2_097_152) return false;
        addParentDirectories(path);
        programFiles.put(path, value);
        if (path.equals("main.py")) mainPy = value;
        return true;
    }

    public synchronized boolean createProgramFile(String rawPath) {
        String path = normalizeProgramPath(rawPath);
        if (path == null || path.equals("main.py") || path.equals("logs/latest.log") ||
                programFiles.containsKey(path) || programDirectories.size() + programFiles.size() >= 64) return false;
        String parent = parentOf(path);
        if (!parent.isEmpty() && !programDirectories.contains(parent)) return false;
        programFiles.put(path, "");
        return true;
    }

    public synchronized boolean createProgramDirectory(String rawPath) {
        String path = normalizeDirectoryPath(rawPath);
        if (path == null || programFiles.containsKey(path) || programDirectories.contains(path) ||
                programDirectories.size() + programFiles.size() >= 64) return false;
        String parent = parentOf(path);
        if (!parent.isEmpty() && !programDirectories.contains(parent)) return false;
        programDirectories.add(path);
        return true;
    }

    /**
     * Move a file or directory into an existing directory in this robot's own filesystem.
     * The main program and runtime logs are reserved and cannot be moved.
     */
    public synchronized boolean moveProgramPath(String rawSource, String rawTargetDirectory) {
        String source = normalizeDirectoryPath(rawSource);
        String targetDirectory = rawTargetDirectory == null || rawTargetDirectory.isEmpty()
                ? "" : normalizeDirectoryPath(rawTargetDirectory);
        if (source == null || source.isBlank() || targetDirectory == null ||
                source.equals("main.py") || source.equals("logs") ||
                source.startsWith("logs/") || source.equals("info.txt") ||
                (!targetDirectory.isEmpty() && !programDirectories.contains(targetDirectory)) ||
                (!targetDirectory.isEmpty() && (targetDirectory.equals("logs") || targetDirectory.startsWith("logs/")))) {
            return false;
        }

        boolean isFile = programFiles.containsKey(source);
        boolean isDirectory = programDirectories.contains(source);
        if (!isFile && !isDirectory) return false;
        if (isDirectory && (targetDirectory.equals(source) || targetDirectory.startsWith(source + "/"))) return false;

        String fileName = source.substring(source.lastIndexOf('/') + 1);
        String destination = targetDirectory.isEmpty() ? fileName : targetDirectory + "/" + fileName;
        if (destination.equals(source) || destination.length() > 128 ||
                destination.equals("main.py") || destination.equals("logs") ||
                destination.startsWith("logs/") || programFiles.containsKey(destination) ||
                programDirectories.contains(destination)) return false;

        String destinationParent = parentOf(destination);
        if (!destinationParent.isEmpty() && !programDirectories.contains(destinationParent)) return false;

        if (isFile) {
            String contents = programFiles.remove(source);
            if (contents == null) return false;
            programFiles.put(destination, contents);
            addParentDirectories(destination);
            return true;
        }

        String sourcePrefix = source + "/";
        List<String> movingDirectories = programDirectories.stream()
                .filter(path -> path.equals(source) || path.startsWith(sourcePrefix)).toList();
        Map<String, String> movingFiles = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : programFiles.entrySet()) {
            if (entry.getKey().startsWith(sourcePrefix)) movingFiles.put(entry.getKey(), entry.getValue());
        }

        Map<String, String> relocatedFiles = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : movingFiles.entrySet()) {
            String relocated = destination + entry.getKey().substring(source.length());
            if (relocated.length() > 128 || programFiles.containsKey(relocated) ||
                    programDirectories.contains(relocated)) return false;
            relocatedFiles.put(relocated, entry.getValue());
        }
        List<String> relocatedDirectories = new ArrayList<>();
        for (String directory : movingDirectories) {
            String relocated = destination + directory.substring(source.length());
            if (relocated.length() > 128 ||
                    (programDirectories.contains(relocated) && !movingDirectories.contains(relocated)) ||
                    programFiles.containsKey(relocated)) return false;
            relocatedDirectories.add(relocated);
        }

        movingFiles.keySet().forEach(programFiles::remove);
        movingDirectories.forEach(programDirectories::remove);
        programFiles.putAll(relocatedFiles);
        programDirectories.addAll(relocatedDirectories);
        addParentDirectories(destination);
        return true;
    }

    public synchronized boolean deleteProgramPath(String rawPath) {
        String path = normalizeDirectoryPath(rawPath);
        if (path == null || path.isEmpty() || path.equals("main.py") ||
                path.equals("logs") || path.equals("logs/latest.log")) return false;
        if (programFiles.remove(path) != null) return true;
        if (!programDirectories.contains(path)) return false;
        String prefix = path + "/";
        programFiles.keySet().removeIf(file -> file.startsWith(prefix));
        programDirectories.removeIf(dir -> dir.equals(path) || dir.startsWith(prefix));
        return true;
    }

    public synchronized String getProgramExplorerEntries(String virtualRoot) {
        StringBuilder result = new StringBuilder();
        programDirectories.stream().sorted().forEach(path ->
                result.append("D|").append(virtualRoot).append('/').append(path).append('\n'));
        programFiles.keySet().stream().sorted().forEach(path ->
                result.append("F|").append(virtualRoot).append('/').append(path).append('\n'));
        result.append("F|").append(virtualRoot).append("/logs/latest.log\n");
        return result.toString();
    }

    public synchronized void importProgramData(Map<String, String> source, Set<String> directories) {
        if (source != null && !source.isEmpty()) {
            String importedLogs = source.get("logs/latest.log");
            if (importedLogs != null) setLogs(importedLogs);
            setProgramFiles(source);
        }
        if (directories != null) setProgramDirectories(directories);
    }

    public synchronized boolean hasCustomProgramData() {
        boolean extraFiles = programFiles.entrySet().stream().anyMatch(entry ->
                !entry.getKey().equals("main.py") &&
                !(entry.getKey().equals(RobotAutomationConfig.FILE_PATH)
                        && entry.getValue().equals(RobotAutomationConfig.DEFAULT_JSON)));
        return extraFiles || programDirectories.size() > 3 || !mainPy.equals("print(\"Robot online\")\n");
    }

    private void addParentDirectories(String path) {
        String parent = parentOf(path);
        while (!parent.isEmpty()) {
            programDirectories.add(parent);
            parent = parentOf(parent);
        }
    }

    private static String normalizeProgramPath(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 128 ||
                raw.startsWith("/") || raw.startsWith("\\\\") || raw.contains("\\\\") ||
                raw.contains("..") || !raw.matches("[A-Za-z0-9 _./-]+")) return null;
        String path = raw.equals("robot/main.py") ? "main.py" : raw;
        if (path.equals("logs/latest.log")) return path;
        String extensionPath = path.toLowerCase(java.util.Locale.ROOT);
        if (!(extensionPath.endsWith(".py") || extensionPath.endsWith(".txt") ||
                extensionPath.endsWith(".json") || extensionPath.endsWith(".rflow"))) return null;
        return path;
    }

    private static String normalizeDirectoryPath(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 128 ||
                raw.startsWith("/") || raw.contains("\\\\") || raw.contains("..") ||
                !raw.matches("[A-Za-z0-9 _./-]+")) return null;
        return raw;
    }

    private static String parentOf(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }

    public String getRobotName() {
        Component customName = getCustomName();
        return customName == null ? "Robot" : customName.getString();
    }

    public void setRobotName(String value) {
        String safe = value == null ? "" : value.strip();
        safe = safe.replaceAll("[^A-Za-z0-9 _.-]", "").strip();
        safe = safe.substring(0, Math.min(safe.length(), 32));
        if (safe.isEmpty() || safe.equals(".") || safe.equals("..")) safe = createGeneratedRobotName();
        setCustomName(Component.literal(safe));
        setCustomNameVisible(true);
        if (level() instanceof ServerLevel serverLevel && linkedComputerPos != null) {
            dev.silverwall.programmablerobot.network.RobotNetworking.refreshComputerExplorer(serverLevel, linkedComputerPos);
        }
    }

    private static String createGeneratedRobotName() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        String alphabet = "abcdefghijklmnopqrstuvwxyz";
        StringBuilder prefix = new StringBuilder(4);
        for (int i = 0; i < 4; i++) prefix.append(alphabet.charAt(random.nextInt(alphabet.length())));
        String[] names = {"botlin", "mochi", "pippin", "niblet", "biscuit", "sprout",
                "bloop", "miso", "toki", "wisp", "pixel", "bean", "bubbles", "nori", "doodle"};
        return prefix + "-" + names[random.nextInt(names.length)] + "-" + random.nextInt(1000, 10_000);
    }

    public RobotAutomationState getAutomationState() {
        return automationState;
    }

    public String getAutomationLastEvent() {
        return safeAutomationSummary(automationState.lastEvent, 40);
    }

    public String getAutomationLastOutcome() {
        return safeAutomationSummary(automationState.lastOutcome, 120);
    }

    private static String safeAutomationSummary(String value, int maximum) {
        if (value == null) return "";
        String safe = value.replace('|', '/').replace('\r', ' ').replace('\n', ' ').strip();
        return safe.substring(0, Math.min(maximum, safe.length()));
    }

    public synchronized String getLogs() {
        return logs;
    }

    public synchronized void setLogs(String value) {
        logs = value == null ? "" : value.substring(0, Math.min(value.length(), 30_000));
    }

    public synchronized void appendLog(String line) {
        String safeLine = line == null ? "" : line.substring(0, Math.min(line.length(), 2_000));
        String next = logs + safeLine + "\n";
        if (next.length() > 30_000) {
            int start = next.length() - 30_000;
            int newline = next.indexOf('\n', start);
            next = next.substring(newline >= 0 ? newline + 1 : start);
        }
        logs = next;
        if (level() instanceof ServerLevel serverLevel && linkedComputerPos != null) {
            dev.silverwall.programmablerobot.network.RobotNetworking.broadcastLogUpdate(serverLevel, linkedComputerPos, this);
        }
    }

    public BlockPos getLinkedComputerPos() {
        return linkedComputerPos;
    }

    public void setLinkedComputerPos(BlockPos pos) {
        if (Objects.equals(linkedComputerPos, pos)) return;
        BlockPos previous = linkedComputerPos;
        linkedComputerPos = pos;
        if (level() instanceof ServerLevel serverLevel) {
            if (previous != null) dev.silverwall.programmablerobot.network.RobotNetworking.refreshComputerExplorer(serverLevel, previous);
            if (pos != null) {
                if (serverLevel.getBlockEntity(pos) instanceof dev.silverwall.programmablerobot.block.ComputerBlockEntity computer) {
                    computer.migrateLegacyProgramTo(this);
                }
                dev.silverwall.programmablerobot.network.RobotNetworking.refreshComputerExplorer(serverLevel, pos);
            }
        }
    }

    /** Maintains a shared 3x3 forced-chunk area around this robot. */
    private static long chunkKey(int x, int z) {
        return ((long) z << 32) | (x & 0xFFFFFFFFL);
    }

    private void syncChunkAnchor() {
        if (!(level() instanceof ServerLevel serverLevel)) return;
        Set<Long> desired = new HashSet<>();
        if (hasUpgrade(RobotUpgrade.CHUNK_ANCHOR)) {
            int centerX = blockPosition().getX() >> 4;
            int centerZ = blockPosition().getZ() >> 4;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) desired.add(chunkKey(centerX + dx, centerZ + dz));
            }
        }

        // Restore ownership from NBT first so a removed module also releases
        // the previous forced set after a world restart.
        for (long key : new HashSet<>(ownedAnchorChunks)) {
            if (!registeredAnchorChunks.contains(key)) registerAnchorChunk(serverLevel, key, true);
        }
        for (long key : desired) {
            if (!registeredAnchorChunks.contains(key)) {
                registerAnchorChunk(serverLevel, key, ownedAnchorChunks.contains(key));
            }
        }
        for (long key : new HashSet<>(registeredAnchorChunks)) {
            if (!desired.contains(key)) unregisterAnchorChunk(serverLevel, key);
        }

        ownedAnchorChunks.clear();
        synchronized (ANCHOR_CHUNK_REFERENCES) {
            Map<Long, AnchorChunkRef> refs = ANCHOR_CHUNK_REFERENCES.get(serverLevel);
            if (refs != null) {
                for (long key : registeredAnchorChunks) {
                    AnchorChunkRef ref = refs.get(key);
                    if (ref != null && ref.forcedByRobot) ownedAnchorChunks.add(key);
                }
            }
        }
    }

    private void registerAnchorChunk(ServerLevel serverLevel, long key, boolean persistedOwnership) {
        synchronized (ANCHOR_CHUNK_REFERENCES) {
            Map<Long, AnchorChunkRef> refs = ANCHOR_CHUNK_REFERENCES.computeIfAbsent(
                    serverLevel, ignored -> new java.util.HashMap<>());
            AnchorChunkRef ref = refs.get(key);
            if (ref == null) {
                boolean alreadyForced = serverLevel.getChunkSource().getForceLoadedChunks().contains(key);
                boolean forcedByRobot = persistedOwnership || !alreadyForced;
                if (!alreadyForced) {
                    serverLevel.getChunkSource().updateChunkForced(
                            new ChunkPos((int) key, (int) (key >> 32)), true);
                }
                refs.put(key, new AnchorChunkRef(forcedByRobot));
            } else {
                ref.references++;
            }
            registeredAnchorChunks.add(key);
        }
    }

    private void unregisterAnchorChunk(ServerLevel serverLevel, long key) {
        synchronized (ANCHOR_CHUNK_REFERENCES) {
            Map<Long, AnchorChunkRef> refs = ANCHOR_CHUNK_REFERENCES.get(serverLevel);
            if (refs == null) {
                registeredAnchorChunks.remove(key);
                return;
            }
            AnchorChunkRef ref = refs.get(key);
            if (ref != null && --ref.references <= 0) {
                refs.remove(key);
                if (ref.forcedByRobot) {
                    serverLevel.getChunkSource().updateChunkForced(
                            new ChunkPos((int) key, (int) (key >> 32)), false);
                }
            }
            if (refs.isEmpty()) ANCHOR_CHUNK_REFERENCES.remove(serverLevel);
            registeredAnchorChunks.remove(key);
        }
    }

    private void releaseChunkAnchors() {
        if (!(level() instanceof ServerLevel serverLevel)) return;
        for (long key : new HashSet<>(registeredAnchorChunks)) unregisterAnchorChunk(serverLevel, key);
        ownedAnchorChunks.clear();
    }

    /** Releases anchor tickets when the robot is actually removed from the world. */
    public void releaseChunkAnchorsForRemoval() {
        releaseChunkAnchors();
    }

    private void updateComputerLink() {
        if (!(level() instanceof ServerLevel serverLevel)) return;
        double range = hasUpgrade(RobotUpgrade.ANTENNA) ? 35.0D : 3.0D;
        double rangeSquared = range * range;
        BlockPos nearest = null;
        double nearestDistance = rangeSquared + 1.0E-4D;
        for (BlockPos candidate : dev.silverwall.programmablerobot.block.ComputerBlockEntity
                .getLoadedComputerPositions(serverLevel)) {
            if (!serverLevel.hasChunkAt(candidate) ||
                    !(serverLevel.getBlockEntity(candidate) instanceof dev.silverwall.programmablerobot.block.ComputerBlockEntity)) continue;
            double distance = Vec3.atCenterOf(candidate).distanceToSqr(position());
            if (distance <= rangeSquared && distance < nearestDistance) {
                nearest = candidate.immutable();
                nearestDistance = distance;
            }
        }
        setLinkedComputerPos(nearest);
    }

    @Override
    public boolean hurtServer(ServerLevel serverLevel, DamageSource source, float amount) {
        boolean wasAlive = isAlive();
        float adjustedAmount = hasUpgrade(RobotUpgrade.ARMOR_PLATING) ? amount * 0.70F : amount;
        boolean hurt = super.hurtServer(serverLevel, source, adjustedAmount);
        if (hurt && wasAlive && !isAlive()) releaseChunkAnchors();
        if (hurt && wasAlive && !isAlive() &&
                (source.getEntity() instanceof RobotEntity || robotAttackCreditTicks > 0)) {
            ItemEntity dropped = new ItemEntity(serverLevel, getX(), getY() + 0.25D, getZ(),
                    new ItemStack(ModItems.WINDING_THE_RAM_DISC));
            dropped.setDefaultPickUpDelay();
            serverLevel.addFreshEntity(dropped);
        }
        return hurt;
    }

    public synchronized boolean isRunning() {
        return running;
    }

    /** Atomically claims the robot for one script/workflow run, excluding manual remote control. */
    public synchronized boolean tryBeginProgram() {
        if (!isAlive() || running || robotRemoteController != null) return false;
        setRunning(true);
        return true;
    }

    public synchronized void setRunning(boolean running) {
        this.running = running;
        if (!running && "RUNNING".equals(runtimeMessage)) {
            runtimeMessage = "STOPPED";
        } else if (running) {
            runtimeMessage = "RUNNING";
        }
    }

    public String getRuntimeMessage() {
        return runtimeMessage;
    }

    public void setRuntimeMessage(String message) {
        runtimeMessage = message == null ? "" : message.substring(0, Math.min(message.length(), 240));
    }

    /** Allows only one player to operate this entity's inventory menu at a time. */
    public synchronized boolean tryAcquireRobotMenu(UUID playerId) {
        if (playerId == null || !isAlive() || robotPickupOwner != null || !canBeAccessedBy(playerId)) return false;
        if (robotMenuOwner != null && !robotMenuOwner.equals(playerId)) return false;
        if (robotRemoteController != null && !robotRemoteController.equals(playerId)) return false;
        robotMenuOwner = playerId;
        return true;
    }

    public synchronized boolean isRobotMenuOwner(UUID playerId) {
        return playerId != null && playerId.equals(robotMenuOwner) && robotPickupOwner == null
                && canBeAccessedBy(playerId);
    }

    public synchronized void releaseRobotMenu(UUID playerId) {
        if (playerId != null && playerId.equals(robotMenuOwner)) robotMenuOwner = null;
    }

    /** One-shot server-side claim prevents duplicate pickup packets or competing menus. */
    public synchronized boolean tryBeginRobotPickup(UUID playerId) {
        if (playerId == null || !isAlive() || robotPickupOwner != null
                || !playerId.equals(robotMenuOwner)) return false;
        robotPickupOwner = playerId;
        return true;
    }

    public synchronized void cancelRobotPickup(UUID playerId) {
        if (playerId != null && playerId.equals(robotPickupOwner)) robotPickupOwner = null;
    }

    /** Grants an exclusive remote-control lease without deleting or moving the robot. */
    public synchronized boolean tryAcquireRemoteControl(UUID playerId) {
        if (playerId == null || !isAlive() || running || robotPickupOwner != null || !canBeAccessedBy(playerId)) return false;
        if (robotRemoteController != null && !robotRemoteController.equals(playerId)) return false;
        if (robotMenuOwner != null && !robotMenuOwner.equals(playerId)) return false;
        if (action != Action.NONE) cancelRobotAction();
        setWandering(false, 0);
        robotRemoteController = playerId;
        remoteForward = 0.0F;
        remoteStrafe = 0.0F;
        remoteJump = false;
        remoteJumpWasDown = false;
        remoteInputTicks = 0;
        return true;
    }

    public synchronized boolean canAcquireRemoteControl(UUID playerId) {
        return playerId != null && isAlive() && !running && canBeAccessedBy(playerId) && robotPickupOwner == null
                && (robotRemoteController == null || robotRemoteController.equals(playerId))
                && (robotMenuOwner == null || robotMenuOwner.equals(playerId));
    }

    public synchronized boolean isRemoteControlled() {
        return robotRemoteController != null;
    }

    public synchronized boolean isRemoteControlledBy(UUID playerId) {
        return playerId != null && playerId.equals(robotRemoteController);
    }

    public synchronized void releaseRemoteControl(UUID playerId) {
        if (playerId != null && playerId.equals(robotRemoteController)) {
            robotRemoteController = null;
            remoteForward = 0.0F;
            remoteStrafe = 0.0F;
            remoteJump = false;
            remoteDown = false;
            remoteJumpWasDown = false;
            remoteInputTicks = 0;
            getEntityData().set(DATA_WALKING, false);
            getEntityData().set(DATA_JUMPING, false);
            getEntityData().set(DATA_ACTION_TICKS, 0);
        }
    }

    /** True while a scripted or remote movement/mining action is in progress. */
    public boolean isPerformingAction() {
        return action != Action.NONE;
    }

    public NonNullList<ItemStack> getRobotInventory() {
        return inventory;
    }

    public NonNullList<ItemStack> getRobotUpgrades() {
        return upgrades;
    }

    /** The server-synchronized bit mask used by the client renderer for installed modules. */
    public int getRobotUpgradeMask() {
        return getEntityData().get(DATA_UPGRADE_MASK);
    }

    public void setRobotUpgrade(int slot, ItemStack stack) {
        if (slot < 0 || slot >= upgrades.size()) return;
        ItemStack safe = stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
        upgrades.set(slot, safe);
        if (!hasUpgrade(RobotUpgrade.JETPACK) && jetpackEnabled) setJetpackEnabled(false);
        battery = Math.min(battery, getBatteryCapacity());
        syncBatteryData();
        syncRobotUpgradeMask();
    }

    private void syncRobotUpgradeMask() {
        if (level().isClientSide()) return;
        int mask = RobotUpgrade.maskOf(upgrades);
        if (getEntityData().get(DATA_UPGRADE_MASK) != mask) getEntityData().set(DATA_UPGRADE_MASK, mask);
    }

    public String getRobotColor() {
        return getEntityData().get(DATA_ROBOT_COLOR);
    }

    public void setRobotColor(String color) {
        if (level().isClientSide()) return;
        String safe = normalizeRobotColor(color);
        if (!safe.equals(getEntityData().get(DATA_ROBOT_COLOR))) getEntityData().set(DATA_ROBOT_COLOR, safe);
    }

    public static String normalizeRobotColor(String color) {
        return color != null && ROBOT_COLORS.contains(color) ? color : DEFAULT_ROBOT_COLOR;
    }

    public static boolean isSupportedRobotColor(String color) {
        return color != null && ROBOT_COLORS.contains(color);
    }

    public ItemStack getRobotHand() {
        return getItemInHand(InteractionHand.MAIN_HAND);
    }

    public void setRobotHand(ItemStack stack) {
        setItemInHand(InteractionHand.MAIN_HAND, stack);
    }

    public List<String> inventorySummary() {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack stack = inventory.get(i);
            if (!stack.isEmpty()) {
                lines.add(i + ": " + stack.getCount() + "x " +
                        net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()));
            }
        }
        if (!getRobotHand().isEmpty()) {
            lines.add("hand: " + getRobotHand().getCount() + "x " +
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(getRobotHand().getItem()));
        }
        return lines;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putString("main_py", mainPy);
        output.putString("robot_logs", logs);
        output.putInt("robot_battery", battery);
        output.putString("robot_color", getRobotColor());
        if (robotOwner != null) output.putString("robot_owner", robotOwner.toString());
        output.putString("robot_anchor_chunks", GSON.toJson(ownedAnchorChunks));
        output.putString("robot_program_files", GSON.toJson(programFiles));
        output.putString("robot_program_directories", GSON.toJson(programDirectories));
        output.putString("robot_automation_state", GSON.toJson(automationState));
        output.putBoolean("has_linked_computer", linkedComputerPos != null);
        if (linkedComputerPos != null) {
            output.putInt("computer_x", linkedComputerPos.getX());
            output.putInt("computer_y", linkedComputerPos.getY());
            output.putInt("computer_z", linkedComputerPos.getZ());
        }
        // Store only occupied slots. Dense ItemStack.CODEC lists containing EMPTY
        // values can fail as a whole and silently lose the robot's item storage.
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.get(slot);
            if (!stack.isEmpty()) output.store("robot_inventory_slot_" + slot, ItemStack.CODEC, stack);
        }
        ItemStack hand = getRobotHand();
        if (!hand.isEmpty()) {
            output.store("robot_hand", ItemStack.CODEC, hand);
        }
        for (int slot = 0; slot < upgrades.size(); slot++) {
            ItemStack stack = upgrades.get(slot);
            if (!stack.isEmpty()) output.store("robot_upgrade_slot_" + slot, ItemStack.CODEC, stack.copyWithCount(1));
        }
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        if (getCustomName() == null) setRobotName(createGeneratedRobotName());
        mainPy = input.getStringOr("main_py", mainPy);
        logs = input.getStringOr("robot_logs", logs);
        battery = Math.max(1, Math.min(250, input.getIntOr("robot_battery", 100)));
        setRobotColor(input.getStringOr("robot_color", DEFAULT_ROBOT_COLOR));
        String ownerValue = input.getStringOr("robot_owner", "");
        try { robotOwner = ownerValue.isBlank() ? null : UUID.fromString(ownerValue); }
        catch (IllegalArgumentException ignored) { robotOwner = null; }
        ownedAnchorChunks.clear();
        try {
            Set<Long> saved = GSON.fromJson(input.getStringOr("robot_anchor_chunks", "[]"),
                    new TypeToken<Set<Long>>() {}.getType());
            if (saved != null) ownedAnchorChunks.addAll(saved);
        } catch (RuntimeException ignored) { }
        programFiles.clear();
        String savedFiles = input.getStringOr("robot_program_files", "");
        try {
            if (!savedFiles.isBlank()) {
                Map<String, String> restored = GSON.fromJson(savedFiles, PROGRAM_FILES_TYPE);
                if (restored != null) setProgramFiles(restored);
            }
        } catch (RuntimeException ignored) { }
        String savedDirectories = input.getStringOr("robot_program_directories", "");
        try {
            if (!savedDirectories.isBlank()) {
                Set<String> restored = GSON.fromJson(savedDirectories, PROGRAM_DIRECTORIES_TYPE);
                if (restored != null) setProgramDirectories(restored);
            }
        } catch (RuntimeException ignored) { }
        programFiles.put("main.py", mainPy);
        programFiles.putIfAbsent(RobotAutomationConfig.FILE_PATH, RobotAutomationConfig.DEFAULT_JSON);
        try {
            RobotAutomationState restored = GSON.fromJson(
                    input.getStringOr("robot_automation_state", ""), RobotAutomationState.class);
            automationState = restored == null ? new RobotAutomationState() : restored;
            automationState.repair();
        } catch (RuntimeException ignored) {
            automationState = new RobotAutomationState();
        }
        if (input.getBooleanOr("has_linked_computer", false)) {
            linkedComputerPos = new BlockPos(
                    input.getIntOr("computer_x", 0),
                    input.getIntOr("computer_y", 0),
                    input.getIntOr("computer_z", 0)
            );
        } else {
            linkedComputerPos = null;
        }
        // Read the old dense format as a migration fallback, then prefer the
        // sparse per-slot keys used by current versions.
        List<ItemStack> legacyInventory = input.read("robot_inventory", ItemStack.CODEC.listOf()).orElse(List.of());
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack fallback = slot < legacyInventory.size() ? legacyInventory.get(slot) : ItemStack.EMPTY;
            inventory.set(slot, input.read("robot_inventory_slot_" + slot, ItemStack.CODEC).orElse(fallback));
        }
        setRobotHand(input.read("robot_hand", ItemStack.CODEC).orElse(ItemStack.EMPTY));
        List<ItemStack> legacyUpgrades = input.read("robot_upgrades", ItemStack.CODEC.listOf()).orElse(List.of());
        for (int slot = 0; slot < upgrades.size(); slot++) {
            ItemStack fallback = slot < legacyUpgrades.size() ? legacyUpgrades.get(slot) : ItemStack.EMPTY;
            ItemStack restored = input.read("robot_upgrade_slot_" + slot, ItemStack.CODEC).orElse(fallback);
            upgrades.set(slot, restored.isEmpty() ? ItemStack.EMPTY : restored.copyWithCount(1));
        }
        syncRobotUpgradeMask();
        battery = Math.max(1, Math.min(getBatteryCapacity(), battery));
        syncBatteryData();
    }

    public ItemStack createPortableRobotStack() {
        ItemStack portable = dev.silverwall.programmablerobot.item.RobotItem.createStack(
                mainPy, logs, getCustomName() == null ? null : getCustomName().getString(),
                getProgramFiles(), inventory, getRobotHand(), level().registryAccess(),
                getProgramDirectories(), getBatteryLevel(), upgrades, getRobotColor());
        dev.silverwall.programmablerobot.item.RobotItem.setRobotOwner(portable, robotOwner);
        return portable;
    }

    @Override
    public ItemStack getPickResult() {
        return createPortableRobotStack();
    }
}
