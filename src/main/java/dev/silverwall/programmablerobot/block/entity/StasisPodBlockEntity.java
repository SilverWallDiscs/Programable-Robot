package dev.silverwall.programmablerobot.block.entity;

import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.network.StasisPodUiPayload;
import dev.silverwall.programmablerobot.python.RobotPythonRuntime;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.UUID;

public final class StasisPodBlockEntity extends BlockEntity {
    private UUID occupant;
    private UUID pendingRobot;
    private UUID activeRobot;
    private int linkDelay;
    private int returnDelay;
    private float openProgress = 1.0F;
    private UUID inventoryOwner;
    private UUID inventoryRobot;
    private boolean inventorySwapped;
    private NonNullList<ItemStack> operatorInventoryBackup = NonNullList.withSize(41, ItemStack.EMPTY);

    public StasisPodBlockEntity(BlockPos pos, BlockState state) {
        super(dev.silverwall.programmablerobot.registry.ModBlockEntities.STASIS_POD, pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, StasisPodBlockEntity pod) {
        float target = state.getValue(dev.silverwall.programmablerobot.block.StasisPodBlock.OPEN) ? 1.0F : 0.0F;
        if (pod.openProgress < target) pod.openProgress = Math.min(target, pod.openProgress + 0.1F);
        else if (pod.openProgress > target) pod.openProgress = Math.max(target, pod.openProgress - 0.1F);

        if (level.isClientSide() || !(level instanceof ServerLevel serverLevel)) return;

        if (pod.occupant != null) {
            ServerPlayer player = serverLevel.getServer().getPlayerList().getPlayer(pod.occupant);
            if (player == null || player.level() != serverLevel) {
                // Do not discard the saved operator inventory when they disconnect.
                RobotEntity linked = pod.inventoryRobot == null ? null : pod.findRobot(serverLevel, pod.inventoryRobot);
                if (linked != null) linked.releaseRemoteControl(pod.occupant);
                pod.setOpen(true);
                pod.setChanged();
                return;
            }

            if (pod.inventorySwapped && pod.inventoryOwner != null &&
                    pod.inventoryOwner.equals(player.getUUID())) {
                RobotEntity linked = pod.inventoryRobot == null ? null : pod.findRobot(serverLevel, pod.inventoryRobot);
                if (linked == null || !linked.isRemoteControlledBy(player.getUUID())) {
                    pod.restoreInventories(player, linked);
                    pod.activeRobot = null;
                    pod.pendingRobot = null;
                    player.setCamera(player);
                    player.setNoGravity(false);
                    player.setDeltaMovement(Vec3.ZERO);
                    pod.setOpen(true);
                    pod.sendUi(player, "selector", pod.robotList(serverLevel), ZERO_UUID);
                    pod.setChanged();
                    return;
                } else if (player.getCamera() != linked) {
                    player.setCamera(linked);
                    pod.sendUi(player, "linked", "", linked.getUUID());
                }
            }

            // Keep the physical player body secured in the pod while the camera
            // is elsewhere. No collision shape is present inside the cradle.
            Vec3 anchor = pod.bodyAnchor();
            player.setNoGravity(true);
            player.setDeltaMovement(Vec3.ZERO);
            if (player.position().distanceToSqr(anchor) > 0.0025D) {
                player.teleportTo(anchor.x, anchor.y, anchor.z);
            }
        }

        if (pod.pendingRobot != null && pod.linkDelay > 0 && --pod.linkDelay == 0) {
            RobotEntity robot = pod.findRobot(serverLevel, pod.pendingRobot);
            ServerPlayer player = pod.occupant == null ? null :
                    serverLevel.getServer().getPlayerList().getPlayer(pod.occupant);
            if (robot == null || player == null || !robot.isRemoteControlledBy(player.getUUID())) {
                if (robot != null && player != null) robot.releaseRemoteControl(player.getUUID());
                if (player != null) pod.restoreInventories(player, robot);
                pod.pendingRobot = null;
                pod.setOpen(true);
                if (player != null) pod.sendUi(player, "selector", pod.robotList(serverLevel), ZERO_UUID);
                return;
            }
            pod.pendingRobot = null;
            pod.activeRobot = robot.getUUID();
            player.setNoGravity(true);
            player.setDeltaMovement(Vec3.ZERO);
            player.setCamera(robot);
            pod.sendUi(player, "linked", "", robot.getUUID());
            pod.setChanged();
        }

        if (pod.returnDelay > 0 && --pod.returnDelay == 0 && pod.occupant != null) {
            ServerPlayer player = serverLevel.getServer().getPlayerList().getPlayer(pod.occupant);
            if (player != null) pod.sendUi(player, "selector", pod.robotList(serverLevel), ZERO_UUID);
        }
    }

    public float getOpenProgress(float partialTick) {
        return Math.max(0.0F, Math.min(1.0F, openProgress));
    }

    public void interact(ServerPlayer player) {
        if (level == null || level.isClientSide() || !(level instanceof ServerLevel serverLevel)) return;
        if (occupant != null && !occupant.equals(player.getUUID())) {
            player.displayClientMessage(Component.literal("This stasis pod is occupied."), true);
            return;
        }
        if (occupant == null) {
            occupant = player.getUUID();
            Vec3 anchor = bodyAnchor();
                player.teleportTo(anchor.x, anchor.y, anchor.z);
            float bodyYaw = getBlockState().getValue(dev.silverwall.programmablerobot.block.StasisPodBlock.FACING).toYRot() + 90.0F;
            player.setYRot(bodyYaw);
            player.setYHeadRot(bodyYaw);
            player.setYBodyRot(bodyYaw);
        }
        player.setNoGravity(true);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0.0F;
        setOpen(true);
        sendUi(player, "selector", robotList(serverLevel), ZERO_UUID);
        setChanged();
    }

    public void chooseRobot(ServerPlayer player, UUID robotId) {
        if (level == null || !(level instanceof ServerLevel serverLevel) ||
                occupant == null || !occupant.equals(player.getUUID()) || activeRobot != null ||
                pendingRobot != null) return;
        RobotEntity robot = findRobot(serverLevel, robotId);
        if (robot == null || robot.distanceToSqr(Vec3.atCenterOf(worldPosition)) > 40.0D * 40.0D ||
                !robot.tryBeginRemoteControl(player.getUUID())) {
            player.displayClientMessage(Component.literal("That robot is unavailable."), true);
            sendUi(player, "selector", robotList(serverLevel), ZERO_UUID);
            return;
        }

        RobotPythonRuntime.stop(robot);
        if (!swapInventoriesToRobot(player, robot)) {
            robot.releaseRemoteControl(player.getUUID());
            player.displayClientMessage(Component.literal("Could not initialize the robot inventory link."), true);
            return;
        }
        pendingRobot = robotId;
        linkDelay = 28;
        setOpen(false);
        sendUi(player, "linking", "", robotId);
        setChanged();
    }

    public void disconnect(ServerPlayer player) {
        if (level == null || !(level instanceof ServerLevel serverLevel) ||
                occupant == null || !occupant.equals(player.getUUID())) return;

        RobotEntity robot = activeRobot == null ? null : findRobot(serverLevel, activeRobot);
        restoreInventories(player, robot);
        if (robot != null) robot.releaseRemoteControl(player.getUUID());
        if (pendingRobot != null) {
            RobotEntity pending = findRobot(serverLevel, pendingRobot);
            if (pending != null) pending.releaseRemoteControl(player.getUUID());
        }
        pendingRobot = null;
        activeRobot = null;
        linkDelay = 0;
        player.setCamera(player);
        player.setNoGravity(true);
        player.setDeltaMovement(Vec3.ZERO);
        setOpen(true);
        returnDelay = 30;
        sendUi(player, "returning", "", ZERO_UUID);
        setChanged();
    }

    public void exit(ServerPlayer player) {
        if (level == null || !(level instanceof ServerLevel serverLevel) ||
                occupant == null || !occupant.equals(player.getUUID())) return;
        RobotEntity robot = activeRobot == null ? null : findRobot(serverLevel, activeRobot);
        if (robot == null && inventoryRobot != null) robot = findRobot(serverLevel, inventoryRobot);
        restoreInventories(player, robot);
        if (robot != null) robot.releaseRemoteControl(player.getUUID());
        RobotEntity pending = pendingRobot == null ? null : findRobot(serverLevel, pendingRobot);
        if (pending != null) pending.releaseRemoteControl(player.getUUID());
        activeRobot = null;
        pendingRobot = null;
        linkDelay = 0;
        player.closeContainer();
        player.setCamera(player);
        player.setNoGravity(false);
        player.setDeltaMovement(Vec3.ZERO);
        Vec3 exit = safeExitPosition(player);
        player.teleportTo(exit.x, exit.y, exit.z);
        occupant = null;
        returnDelay = 0;
        sendUi(player, "exited", "", ZERO_UUID);
        setOpen(true);
        setChanged();
    }

    /** Called before the block is removed so an occupant is never trapped. */
    public void ejectForBreak() {
        if (!(level instanceof ServerLevel serverLevel) || occupant == null) return;
        ServerPlayer player = serverLevel.getServer().getPlayerList().getPlayer(occupant);
        if (player != null) {
            RobotEntity robot = activeRobot == null ? null : findRobot(serverLevel, activeRobot);
            if (robot == null && inventoryRobot != null) robot = findRobot(serverLevel, inventoryRobot);
            restoreInventories(player, robot);
            if (robot != null) robot.releaseRemoteControl(player.getUUID());
            player.setCamera(player);
            player.setNoGravity(false);
            player.setDeltaMovement(Vec3.ZERO);
            Vec3 exit = exitPosition();
            player.teleportTo(exit.x, exit.y, exit.z);
            sendUi(player, "exited", "", ZERO_UUID);
        }
        occupant = null;
        activeRobot = null;
        pendingRobot = null;
        linkDelay = 0;
        setOpen(true);
        setChanged();
    }

    public boolean isOccupiedBy(UUID playerId) {
        return occupant != null && occupant.equals(playerId);
    }

    public boolean isRemoteSession(UUID playerId, UUID robotId) {
        return occupant != null && occupant.equals(playerId) &&
                activeRobot != null && activeRobot.equals(robotId);
    }

    private void clearSession(ServerLevel serverLevel, boolean notify) {
        if (activeRobot != null) {
            RobotEntity robot = findRobot(serverLevel, activeRobot);
            if (robot != null && occupant != null) robot.releaseRemoteControl(occupant);
        }
        if (pendingRobot != null) {
            RobotEntity robot = findRobot(serverLevel, pendingRobot);
            if (robot != null && occupant != null) robot.releaseRemoteControl(occupant);
        }
        occupant = null;
        pendingRobot = null;
        activeRobot = null;
        linkDelay = 0;
        returnDelay = 0;
        setOpen(true);
        setChanged();
    }

    private boolean swapInventoriesToRobot(ServerPlayer player, RobotEntity robot) {
        if (inventorySwapped || player == null || robot == null) return false;
        NonNullList<ItemStack> snapshot = NonNullList.withSize(player.getInventory().getContainerSize(), ItemStack.EMPTY);
        for (int slot = 0; slot < snapshot.size(); slot++) snapshot.set(slot, player.getInventory().getItem(slot).copy());
        operatorInventoryBackup = snapshot;
        inventoryOwner = player.getUUID();
        inventoryRobot = robot.getUUID();
        player.getInventory().clearContent();
        for (int slot = 0; slot < 27; slot++) {
            player.getInventory().setItem(slot + 9, robot.getRobotInventory().get(slot).copy());
            robot.getRobotInventory().set(slot, ItemStack.EMPTY);
        }
        player.getInventory().setItem(player.getInventory().getSelectedSlot(), robot.getRobotHand().copy());
        robot.setRobotHand(ItemStack.EMPTY);
        inventorySwapped = true;
        player.getInventory().setChanged();
        setChanged();
        return true;
    }

    private void restoreInventories(ServerPlayer player, RobotEntity robot) {
        if (!inventorySwapped || player == null || inventoryOwner == null ||
                !inventoryOwner.equals(player.getUUID())) return;
        boolean returnedToRobot = robot != null && robot.isAlive() &&
                inventoryRobot != null && inventoryRobot.equals(robot.getUUID());
        NonNullList<ItemStack> orphanedItems = NonNullList.create();
        if (returnedToRobot) {
            for (int slot = 0; slot < 27; slot++) {
                robot.getRobotInventory().set(slot, player.getInventory().getItem(slot + 9).copy());
                player.getInventory().setItem(slot + 9, ItemStack.EMPTY);
            }
            int selected = player.getInventory().getSelectedSlot();
            robot.setRobotHand(player.getInventory().getItem(selected).copy());
            player.getInventory().setItem(selected, ItemStack.EMPTY);
            for (int slot = 0; slot < 9; slot++) {
                if (slot == selected) continue;
                ItemStack extra = player.getInventory().getItem(slot);
                if (!extra.isEmpty()) {
                    storeInRobotInventory(robot, extra.copy());
                    player.getInventory().setItem(slot, ItemStack.EMPTY);
                }
            }
        } else {
            // The robot entity may have unloaded while the operator was linked.
            // Keep every remote item; recover it into the operator inventory or
            // drop overflow at the pod instead of silently deleting it.
            for (int slot = 0; slot < 36; slot++) {
                ItemStack stack = player.getInventory().getItem(slot);
                if (!stack.isEmpty()) orphanedItems.add(stack.copy());
                player.getInventory().setItem(slot, ItemStack.EMPTY);
            }
        }
        player.getInventory().clearContent();
        for (int slot = 0; slot < operatorInventoryBackup.size() && slot < player.getInventory().getContainerSize(); slot++) {
            player.getInventory().setItem(slot, operatorInventoryBackup.get(slot).copy());
        }
        if (!orphanedItems.isEmpty()) {
            for (ItemStack stack : orphanedItems) {
                if (!player.getInventory().add(stack) &&
                        player.level() instanceof ServerLevel serverLevel) {
                    net.minecraft.world.entity.item.ItemEntity drop =
                            new net.minecraft.world.entity.item.ItemEntity(
                                    serverLevel, player.getX(), player.getY() + 0.25D, player.getZ(), stack);
                    drop.setDefaultPickUpDelay();
                    serverLevel.addFreshEntity(drop);
                }
            }
        }
        player.getInventory().setChanged();
        operatorInventoryBackup.clear();
        inventoryOwner = null;
        inventoryRobot = null;
        inventorySwapped = false;
        setChanged();
    }

    private void storeInRobotInventory(RobotEntity robot, ItemStack offered) {
        if (offered.isEmpty()) return;
        for (ItemStack stored : robot.getRobotInventory()) {
            if (!stored.isEmpty() && ItemStack.isSameItemSameComponents(stored, offered) && stored.getCount() < stored.getMaxStackSize()) {
                int amount = Math.min(offered.getCount(), stored.getMaxStackSize() - stored.getCount());
                stored.grow(amount);
                offered.shrink(amount);
                if (offered.isEmpty()) return;
            }
        }
        for (int slot = 0; slot < robot.getRobotInventory().size(); slot++) {
            if (robot.getRobotInventory().get(slot).isEmpty()) {
                int amount = Math.min(offered.getCount(), offered.getMaxStackSize());
                robot.getRobotInventory().set(slot, offered.copyWithCount(amount));
                offered.shrink(amount);
                if (offered.isEmpty()) return;
            }
        }
        if (!offered.isEmpty() && level instanceof ServerLevel serverLevel && robot.isAlive()) {
            net.minecraft.world.entity.item.ItemEntity overflow = new net.minecraft.world.entity.item.ItemEntity(
                    serverLevel, robot.getX(), robot.getY() + 0.35D, robot.getZ(), offered);
            overflow.setDefaultPickUpDelay();
            serverLevel.addFreshEntity(overflow);
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putBoolean("pod_inventory_swapped", inventorySwapped);
        output.putInt("pod_inventory_backup_size", operatorInventoryBackup.size());
        output.putInt("pod_link_delay", linkDelay);
        if (occupant != null) output.putString("pod_occupant", occupant.toString());
        if (activeRobot != null) output.putString("pod_active_robot", activeRobot.toString());
        if (pendingRobot != null) output.putString("pod_pending_robot", pendingRobot.toString());
        if (inventoryOwner != null) output.putString("pod_inventory_owner", inventoryOwner.toString());
        if (inventoryRobot != null) output.putString("pod_inventory_robot", inventoryRobot.toString());
        for (int slot = 0; slot < operatorInventoryBackup.size(); slot++) {
            ItemStack stack = operatorInventoryBackup.get(slot);
            if (!stack.isEmpty()) output.store("pod_operator_inventory_" + slot, ItemStack.CODEC, stack);
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        occupant = readUuid(input.getStringOr("pod_occupant", ""));
        activeRobot = readUuid(input.getStringOr("pod_active_robot", ""));
        pendingRobot = readUuid(input.getStringOr("pod_pending_robot", ""));
        inventoryOwner = readUuid(input.getStringOr("pod_inventory_owner", ""));
        inventoryRobot = readUuid(input.getStringOr("pod_inventory_robot", ""));
        inventorySwapped = input.getBooleanOr("pod_inventory_swapped", false);
        linkDelay = Math.max(0, Math.min(40, input.getIntOr("pod_link_delay", 0)));
        int size = Math.max(0, Math.min(64, input.getIntOr("pod_inventory_backup_size", 41)));
        operatorInventoryBackup = NonNullList.withSize(size, ItemStack.EMPTY);
        for (int slot = 0; slot < size; slot++) {
            operatorInventoryBackup.set(slot,
                    input.read("pod_operator_inventory_" + slot, ItemStack.CODEC).orElse(ItemStack.EMPTY));
        }
    }

    private static UUID readUuid(String value) {
        if (value == null || value.isBlank()) return null;
        try { return UUID.fromString(value); }
        catch (IllegalArgumentException ignored) { return null; }
    }

    private Vec3 bodyAnchor() {
        Direction facing = getBlockState().getValue(dev.silverwall.programmablerobot.block.StasisPodBlock.FACING);
        double angle = Math.toRadians(-facing.toYRot());
        double localX = -3.5D / 16.0D;
        double localZ = 0.0D;
        double x = localX * Math.cos(angle) - localZ * Math.sin(angle);
        double z = localX * Math.sin(angle) + localZ * Math.cos(angle);
        return new Vec3(worldPosition.getX() + 0.5D + x,
                worldPosition.getY() + 11.0D / 16.0D,
                worldPosition.getZ() + 0.5D + z);
    }

    private Vec3 safeExitPosition(ServerPlayer player) {
        Direction facing = getBlockState().getValue(dev.silverwall.programmablerobot.block.StasisPodBlock.FACING);
        Direction side = facing.getClockWise();
        Vec3[] candidates = {
                new Vec3(worldPosition.getX() + 0.5D + facing.getStepX() * 2.15D,
                        worldPosition.getY() + 0.05D,
                        worldPosition.getZ() + 0.5D + facing.getStepZ() * 2.15D),
                new Vec3(worldPosition.getX() + 0.5D + side.getStepX() * 2.0D,
                        worldPosition.getY() + 0.05D,
                        worldPosition.getZ() + 0.5D + side.getStepZ() * 2.0D),
                new Vec3(worldPosition.getX() + 0.5D - side.getStepX() * 2.0D,
                        worldPosition.getY() + 0.05D,
                        worldPosition.getZ() + 0.5D - side.getStepZ() * 2.0D),
                new Vec3(worldPosition.getX() + 0.5D,
                        worldPosition.getY() + 5.1D,
                        worldPosition.getZ() + 0.5D)
        };
        for (Vec3 candidate : candidates) {
            if (level.noCollision(player, player.getBoundingBox().move(
                    candidate.x - player.getX(),
                    candidate.y - player.getY(),
                    candidate.z - player.getZ()))) {
                return candidate;
            }
        }
        return candidates[candidates.length - 1];
    }

    private Vec3 exitPosition() {
        Direction facing = getBlockState().getValue(dev.silverwall.programmablerobot.block.StasisPodBlock.FACING);
        return new Vec3(worldPosition.getX() + 0.5D + facing.getStepX() * 2.15D,
                worldPosition.getY() + 0.05D,
                worldPosition.getZ() + 0.5D + facing.getStepZ() * 2.15D);
    }

    private void setOpen(boolean open) {
        if (level == null) return;
        BlockState state = getBlockState();
        if (state.hasProperty(dev.silverwall.programmablerobot.block.StasisPodBlock.OPEN) &&
                state.getValue(dev.silverwall.programmablerobot.block.StasisPodBlock.OPEN) != open) {
            level.setBlock(worldPosition,
                    state.setValue(dev.silverwall.programmablerobot.block.StasisPodBlock.OPEN, open), 3);
        }
    }

    private RobotEntity findRobot(ServerLevel serverLevel, UUID id) {
        if (id == null) return null;
        net.minecraft.world.entity.Entity entity = serverLevel.getEntity(id);
        return entity instanceof RobotEntity robot && robot.isAlive() ? robot : null;
    }

    private String robotList(ServerLevel serverLevel) {
        StringBuilder result = new StringBuilder();
        serverLevel.getEntitiesOfClass(RobotEntity.class, new AABB(worldPosition).inflate(40.0D),
                        robot -> robot.canBeRemoteControlled() &&
                                robot.distanceToSqr(Vec3.atCenterOf(worldPosition)) <= 1600.0D)
                .stream()
                .sorted(Comparator.comparingDouble(robot -> robot.distanceToSqr(Vec3.atCenterOf(worldPosition))))
                .limit(48)
                .forEach(robot -> result.append(robot.getUUID()).append('|')
                        .append(robot.getRobotName().replace('|', ' '))
                        .append('|').append(robot.getBatteryLevel())
                        .append('|').append(Math.round(Math.sqrt(robot.distanceToSqr(Vec3.atCenterOf(worldPosition)))))
                        .append('\n'));
        return result.toString();
    }

    private void sendUi(ServerPlayer player, String mode, String robots, UUID robotId) {
        ServerPlayNetworking.send(player, new StasisPodUiPayload(worldPosition, mode, robots, robotId));
    }

    private static final UUID ZERO_UUID = new UUID(0L, 0L);
}
