package dev.silverwall.programmablerobot.menu;

import dev.silverwall.programmablerobot.block.entity.StasisPodBlockEntity;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.python.RobotPythonRuntime;
import dev.silverwall.programmablerobot.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Server-authoritative robot storage.
 * Normal mode: storage, hand, upgrades, and player inventory.
 * Remote mode: only the robot's live 27-slot inventory is exposed.
 */
public final class RobotMenu extends AbstractContainerMenu {
    public static final int ROBOT_INVENTORY_SIZE = 27;
    public static final int EQUIPPED_SLOT = 27;
    public static final int UPGRADE_SLOT_START = 28;
    public static final int UPGRADE_SLOT_COUNT = 6;
    public static final int ROBOT_STORAGE_SIZE = 34;

    public static final int PICK_UP_BUTTON = 0;
    public static final int TOGGLE_RUN_BUTTON = 1;
    public static final int REMOTE_DISCONNECT_BUTTON = 2;

    private final RobotEntity robot;
    private final int robotEntityId;
    private final boolean remoteControl;
    private final BlockPos podPos;
    private final int[] clientInfo = new int[2];

    public RobotMenu(int containerId, Inventory playerInventory, RobotMenuData data) {
        this(containerId, playerInventory, null, data.entityId(), data.remoteControl(), data.podPos());
    }

    public RobotMenu(int containerId, Inventory playerInventory, RobotEntity robot) {
        this(containerId, playerInventory, robot, robot.getId(), false, BlockPos.ZERO);
    }

    public RobotMenu(int containerId, Inventory playerInventory, RobotEntity robot,
                     boolean remoteControl, BlockPos podPos) {
        this(containerId, playerInventory, robot, robot.getId(), remoteControl, podPos);
    }

    private RobotMenu(int containerId, Inventory playerInventory, RobotEntity robot,
                      int robotEntityId, boolean remoteControl, BlockPos podPos) {
        super(ModMenus.ROBOT_MENU, containerId);
        this.robot = robot;
        this.robotEntityId = robotEntityId;
        this.remoteControl = remoteControl;
        this.podPos = podPos == null ? BlockPos.ZERO : podPos;
        Container storage = remoteControl
                ? new RemotePlayerStorage(playerInventory)
                : robot == null ? new SimpleContainer(ROBOT_STORAGE_SIZE) : new RobotStorage(robot);

        if (remoteControl) {
            for (int slot = 0; slot < ROBOT_INVENTORY_SIZE; slot++) {
                int x = 17 + (slot % 9) * 18;
                int y = 54 + (slot / 9) * 18;
                addSlot(new Slot(storage, slot, x, y, Slot.Section.CONTAINER));
            }
        } else {
            for (int slot = 0; slot < ROBOT_STORAGE_SIZE; slot++) {
                final int storageSlot = slot;
                int x;
                int y;
                Slot.Section section;
                if (slot < ROBOT_INVENTORY_SIZE) {
                    x = 17 + (slot % 9) * 18;
                    y = 126 + (slot / 9) * 18;
                    section = Slot.Section.CONTAINER;
                } else if (slot == EQUIPPED_SLOT) {
                    x = 78;
                    y = 78;
                    section = Slot.Section.EQUIPMENT;
                } else {
                    int upgrade = slot - UPGRADE_SLOT_START;
                    x = 127 + (upgrade % 3) * 18;
                    y = 78 + (upgrade / 3) * 18;
                    section = Slot.Section.EQUIPMENT;
                }
                addSlot(new Slot(storage, slot, x, y, section) {
                    @Override
                    public int getMaxStackSize(ItemStack stack) {
                        return storageSlot >= UPGRADE_SLOT_START ? 1 : super.getMaxStackSize(stack);
                    }
                });
            }
            addStandardInventorySlots(playerInventory, 17, 194);
        }

        addDataSlot(new DataSlot() {
            @Override
            public int get() { return robot == null ? clientInfo[0] : (robot.isRunning() ? 1 : 0); }
            @Override
            public void set(int value) { clientInfo[0] = value; }
        });
        addDataSlot(new DataSlot() {
            @Override
            public int get() { return robot == null ? clientInfo[1] : robot.getBatteryLevel(); }
            @Override
            public void set(int value) { clientInfo[1] = Math.max(0, Math.min(100, value)); }
        });
    }

    public int getRobotEntityId() { return robotEntityId; }
    public boolean isRemoteControl() { return remoteControl; }
    public BlockPos getPodPos() { return podPos; }
    public boolean isRobotRunning() { return clientInfo[0] != 0; }
    public int getRobotBatteryLevel() { return Math.max(0, Math.min(100, clientInfo[1])); }

    @Override
    public boolean stillValid(Player player) {
        if (robot == null) return true;
        if (!robot.isAlive() || robot.level() != player.level() ||
                !robot.isRobotMenuOwner(player.getUUID())) return false;
        if (!remoteControl) return player.distanceToSqr(robot) <= 64.0D;
        return robot.isRemoteControlledBy(player.getUUID()) &&
                player.level().getBlockEntity(podPos) instanceof StasisPodBlockEntity pod &&
                pod.isRemoteSession(player.getUUID(), robot.getUUID());
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        if (remoteControl || slotIndex < 0 || slotIndex >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(slotIndex);
        if (!slot.hasItem()) return ItemStack.EMPTY;

        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (slotIndex < ROBOT_STORAGE_SIZE) {
            if (!moveItemStackTo(stack, ROBOT_STORAGE_SIZE, slots.size(), true)) return ItemStack.EMPTY;
        } else {
            if (!moveItemStackTo(stack, 0, ROBOT_INVENTORY_SIZE, false)) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return stack.getCount() == original.getCount() ? ItemStack.EMPTY : original;
    }

    @Override
    public boolean clickMenuButton(Player player, int buttonId) {
        if (robot == null || !stillValid(player) || !(player instanceof ServerPlayer serverPlayer)) return false;

        if (remoteControl) {
            if (buttonId != REMOTE_DISCONNECT_BUTTON ||
                    !(serverPlayer.level().getBlockEntity(podPos) instanceof StasisPodBlockEntity pod)) return false;
            pod.disconnect(serverPlayer);
            serverPlayer.closeContainer();
            return true;
        }

        if (buttonId == TOGGLE_RUN_BUTTON) {
            if (robot.isRunning()) RobotPythonRuntime.stop(robot);
            else RobotPythonRuntime.start(robot);
            return true;
        }
        if (buttonId != PICK_UP_BUTTON) return false;

        if (!robot.tryBeginRobotPickup(serverPlayer.getUUID())) return false;
        ItemStack robotItem;
        try {
            RobotPythonRuntime.stop(robot);
            robotItem = robot.createPortableRobotStack();
        } catch (RuntimeException | Error exception) {
            robot.cancelRobotPickup(serverPlayer.getUUID());
            throw exception;
        }

        ServerLevel level = (ServerLevel) serverPlayer.level();
        serverPlayer.closeContainer();
        if (!serverPlayer.getInventory().add(robotItem)) {
            ItemEntity dropped = new ItemEntity(
                    level, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(), robotItem);
            dropped.setDefaultPickUpDelay();
            level.addFreshEntity(dropped);
        }
        robot.discard();
        return true;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (robot != null) robot.releaseRobotMenu(player.getUUID());
    }

    /** Mirrors the 27 robot slots that currently occupy the operator's main inventory. */
    private static final class RemotePlayerStorage implements Container {
        private final Inventory inventory;

        private RemotePlayerStorage(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override public int getContainerSize() { return ROBOT_INVENTORY_SIZE; }
        @Override public boolean isEmpty() {
            for (int slot = 0; slot < ROBOT_INVENTORY_SIZE; slot++) {
                if (!getItem(slot).isEmpty()) return false;
            }
            return true;
        }
        @Override public ItemStack getItem(int slot) {
            return slot < 0 || slot >= ROBOT_INVENTORY_SIZE ? ItemStack.EMPTY : inventory.getItem(slot + 9);
        }
        @Override public ItemStack removeItem(int slot, int amount) {
            if (slot < 0 || slot >= ROBOT_INVENTORY_SIZE) return ItemStack.EMPTY;
            return inventory.removeItem(slot + 9, amount);
        }
        @Override public ItemStack removeItemNoUpdate(int slot) {
            if (slot < 0 || slot >= ROBOT_INVENTORY_SIZE) return ItemStack.EMPTY;
            return inventory.removeItemNoUpdate(slot + 9);
        }
        @Override public void setItem(int slot, ItemStack stack) {
            if (slot >= 0 && slot < ROBOT_INVENTORY_SIZE) inventory.setItem(slot + 9, stack);
        }
        @Override public int getMaxStackSize() { return 64; }
        @Override public void setChanged() { inventory.setChanged(); }
        @Override public boolean stillValid(Player player) { return true; }
        @Override public void clearContent() {
            for (int slot = 0; slot < ROBOT_INVENTORY_SIZE; slot++) setItem(slot, ItemStack.EMPTY);
        }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) {
            return slot >= 0 && slot < ROBOT_INVENTORY_SIZE && stack != null && !stack.isEmpty();
        }
    }

    private static final class RobotStorage implements Container {
        private final RobotEntity robot;
        private RobotStorage(RobotEntity robot) { this.robot = robot; }

        @Override public int getContainerSize() { return ROBOT_STORAGE_SIZE; }
        @Override public boolean isEmpty() {
            for (int slot = 0; slot < ROBOT_STORAGE_SIZE; slot++) if (!getItem(slot).isEmpty()) return false;
            return true;
        }
        @Override public ItemStack getItem(int slot) {
            if (slot < 0 || slot >= ROBOT_STORAGE_SIZE) return ItemStack.EMPTY;
            if (slot < ROBOT_INVENTORY_SIZE) return robot.getRobotInventory().get(slot);
            if (slot == EQUIPPED_SLOT) return robot.getRobotHand();
            return robot.getRobotUpgrades().get(slot - UPGRADE_SLOT_START);
        }
        @Override public ItemStack removeItem(int slot, int amount) {
            ItemStack current = getItem(slot);
            if (current.isEmpty() || amount <= 0) return ItemStack.EMPTY;
            ItemStack removed = current.split(Math.min(amount, current.getCount()));
            if (current.isEmpty()) setItem(slot, ItemStack.EMPTY);
            setChanged();
            return removed;
        }
        @Override public ItemStack removeItemNoUpdate(int slot) {
            ItemStack current = getItem(slot);
            if (current.isEmpty()) return ItemStack.EMPTY;
            ItemStack removed = current.copy();
            setItem(slot, ItemStack.EMPTY);
            return removed;
        }
        @Override public void setItem(int slot, ItemStack stack) {
            if (slot < 0 || slot >= ROBOT_STORAGE_SIZE) return;
            ItemStack safe = stack == null ? ItemStack.EMPTY : stack;
            if (slot >= UPGRADE_SLOT_START && !safe.isEmpty()) safe = safe.copyWithCount(1);
            else if (!safe.isEmpty() && safe.getCount() > safe.getMaxStackSize())
                safe = safe.copyWithCount(safe.getMaxStackSize());
            if (slot < ROBOT_INVENTORY_SIZE) robot.getRobotInventory().set(slot, safe);
            else if (slot == EQUIPPED_SLOT) robot.setRobotHand(safe);
            else robot.getRobotUpgrades().set(slot - UPGRADE_SLOT_START, safe);
            setChanged();
        }
        @Override public int getMaxStackSize() { return 64; }
        @Override public void setChanged() {}
        @Override public boolean stillValid(Player player) {
            return robot.isAlive() && robot.level() == player.level();
        }
        @Override public void clearContent() {
            for (int slot = 0; slot < ROBOT_STORAGE_SIZE; slot++) setItem(slot, ItemStack.EMPTY);
        }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) {
            return slot >= 0 && slot < ROBOT_STORAGE_SIZE && stack != null && !stack.isEmpty();
        }
    }
}
