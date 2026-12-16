package dev.silverwall.programmablerobot.entity;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    private enum Action {
        NONE,
        WALK,
        JUMP,
        MINE
    }

    private String mainPy = """
            print("Robot online")
            """;
    private String logs = "Robot log started.\n";
    private boolean running;
    private String runtimeMessage = "IDLE";
    private final NonNullList<ItemStack> inventory = NonNullList.withSize(27, ItemStack.EMPTY);
    private final Map<String, String> programFiles = new LinkedHashMap<>();
    private static final Gson GSON = new Gson();
    private static final Type PROGRAM_FILES_TYPE =
            new TypeToken<LinkedHashMap<String, String>>() {}.getType();
    private BlockPos linkedComputerPos;

    // The robot uses a small, explicit physics step so Python actions can wait
    // for visible movement while vanilla collision shapes still stop it.
    private Action action = Action.NONE;
    private CompletableFuture<Boolean> actionFuture;
    private Direction actionDirection;
    private double targetX;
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
        programFiles.put("robot/main.py", mainPy);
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
    }

    @Override
    protected void registerGoals() {
        // Robot movement is controlled exclusively by its Python program.
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) {
            // Vanilla AI and gravity are disabled; this controlled step keeps
            // the entity server-authoritative and applies gravity every tick.
            setDeltaMovement(Vec3.ZERO);
            if (action == Action.NONE) {
                moveWithGravity(0.0D, 0.0D);
                tickWalkAnimationGrace();
            } else {
                tickAction();
            }
            pickupNearbyItems();
        }
    }

    private void moveWithGravity(double dx, double dz) {
        if (onGround() && verticalVelocity <= 0.0D) {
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
        if (actionTicks > 40) {
            finishAction(false);
            return;
        }

        double step = Math.min(0.16D, remaining);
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

    private void tickMine() {
        if (!(level() instanceof ServerLevel serverLevel) || miningTarget == null ||
                level().getBlockState(miningTarget).isAir()) {
            finishAction(false);
            return;
        }

        moveWithGravity(0.0D, 0.0D);
        miningProgress = Math.min(1.0F, miningProgress + miningProgressPerTick);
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
        if (action != Action.NONE || isRemoved() || level().isClientSide()) {
            return CompletableFuture.completedFuture(false);
        }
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
        if (direction == null || !direction.getAxis().isHorizontal()) {
            return CompletableFuture.completedFuture(false);
        }
        Vec3 destination = position().add(direction.getStepX(), 0.0D, direction.getStepZ());
        if (!level().noCollision(this, getBoundingBox().move(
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
        for (ItemEntity itemEntity : level().getEntitiesOfClass(
                ItemEntity.class, getBoundingBox().inflate(0.65D))) {
            if (!itemEntity.isAlive() || itemEntity.getItem().isEmpty()) continue;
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

    public void setMainPy(String source) {
        mainPy = source == null ? "" : source.substring(0, Math.min(source.length(), 32_768));
        programFiles.put("robot/main.py", mainPy);
    }

    public synchronized void setProgramFiles(Map<String, String> source) {
        programFiles.clear();
        if (source != null) {
            int total = 0;
            for (Map.Entry<String, String> entry : source.entrySet()) {
                String path = entry.getKey();
                String value = entry.getValue();
                if (path == null || value == null || value.length() > 32_768 ||
                        path.length() > 128 || path.startsWith("/") || path.contains("..") ||
                        !(path.endsWith(".py") || path.endsWith(".txt")) ||
                        path.equals("info.txt") || path.equals("logs/latest.log") ||
                        !path.matches("[A-Za-z0-9 _./-]+")) continue;
                if (programFiles.size() >= 64 || total + value.length() > 262_144) break;
                programFiles.put(path, value);
                total += value.length();
            }
        }
        programFiles.put("robot/main.py", mainPy);
    }

    public synchronized Map<String, String> getProgramFiles() {
        return new LinkedHashMap<>(programFiles);
    }

    public synchronized String getProgramFile(String path) {
        if (path == null || path.length() > 128 || path.startsWith("/") ||
                path.contains("..") || !path.matches("[A-Za-z0-9 _./-]+")) return null;
        return programFiles.get(path);
    }

    public String getRobotName() {
        Component customName = getCustomName();
        return customName == null ? "Robot" : customName.getString();
    }

    public void setRobotName(String value) {
        String safe = value == null ? "" : value.strip();
        safe = safe.substring(0, Math.min(safe.length(), 32));
        if (safe.isEmpty()) {
            setCustomName(null);
            setCustomNameVisible(false);
        } else {
            setCustomName(Component.literal(safe));
            setCustomNameVisible(true);
        }
    }

    public String getLogs() {
        return logs;
    }

    public void setLogs(String value) {
        logs = value == null ? "" : value.substring(0, Math.min(value.length(), 30_000));
    }

    public void appendLog(String line) {
        String safeLine = line == null ? "" : line.substring(0, Math.min(line.length(), 2_000));
        String next = logs + safeLine + "\n";
        if (next.length() > 30_000) {
            int start = next.length() - 30_000;
            int newline = next.indexOf('\n', start);
            next = next.substring(newline >= 0 ? newline + 1 : start);
        }
        logs = next;
    }

    public BlockPos getLinkedComputerPos() {
        return linkedComputerPos;
    }

    public void setLinkedComputerPos(BlockPos pos) {
        linkedComputerPos = pos;
    }

    public boolean isRunning() {
        return running;
    }

    public void setRunning(boolean running) {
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

    public NonNullList<ItemStack> getRobotInventory() {
        return inventory;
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
        output.putString("robot_program_files", GSON.toJson(programFiles));
        output.putBoolean("has_linked_computer", linkedComputerPos != null);
        if (linkedComputerPos != null) {
            output.putInt("computer_x", linkedComputerPos.getX());
            output.putInt("computer_y", linkedComputerPos.getY());
            output.putInt("computer_z", linkedComputerPos.getZ());
        }
        output.store("robot_inventory", ItemStack.CODEC.listOf(), new ArrayList<>(inventory));
        output.store("robot_hand", ItemStack.CODEC, getRobotHand());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        mainPy = input.getStringOr("main_py", mainPy);
        logs = input.getStringOr("robot_logs", logs);
        programFiles.clear();
        String savedFiles = input.getStringOr("robot_program_files", "");
        try {
            if (!savedFiles.isBlank()) {
                Map<String, String> restored = GSON.fromJson(savedFiles, PROGRAM_FILES_TYPE);
                if (restored != null) setProgramFiles(restored);
            }
        } catch (RuntimeException ignored) { }
        programFiles.put("robot/main.py", mainPy);
        if (input.getBooleanOr("has_linked_computer", false)) {
            linkedComputerPos = new BlockPos(
                    input.getIntOr("computer_x", 0),
                    input.getIntOr("computer_y", 0),
                    input.getIntOr("computer_z", 0)
            );
        } else {
            linkedComputerPos = null;
        }
        List<ItemStack> saved = input.read("robot_inventory", ItemStack.CODEC.listOf()).orElse(List.of());
        for (int i = 0; i < inventory.size(); i++) {
            inventory.set(i, i < saved.size() ? saved.get(i) : ItemStack.EMPTY);
        }
        setRobotHand(input.read("robot_hand", ItemStack.CODEC).orElse(ItemStack.EMPTY));
    }

    @Override
    public ItemStack getPickResult() {
        return dev.silverwall.programmablerobot.item.RobotItem.createStack(
                mainPy, logs, getCustomName() == null ? null : getCustomName().getString(),
                getProgramFiles(), inventory, getRobotHand(), level().registryAccess());
    }
}
