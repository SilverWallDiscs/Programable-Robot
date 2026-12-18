package dev.silverwall.programmablerobot.menu;

import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.registry.ModMenus;
import dev.silverwall.programmablerobot.remote.StasisPodSessions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Remote block inventory followed by the selected robot's 27 storage slots. */
public final class StasisContainerMenu extends AbstractContainerMenu {
    public static final int ROBOT_SIZE = 27;

    private final RobotEntity robot;
    private final int robotEntityId;
    private final BlockPos containerPos;
    private final int containerSize;
    private final Container targetContainer;

    public StasisContainerMenu(int containerId, Inventory playerInventory, StasisContainerMenuData data) {
        this(containerId, playerInventory, null, data.robotEntityId(), data.containerPos(),
                new SimpleContainer(Math.max(0, Math.min(54, data.containerSize()))),
                Math.max(0, Math.min(54, data.containerSize())));
    }

    public StasisContainerMenu(int containerId, Inventory playerInventory, RobotEntity robot,
                               BlockPos containerPos, Container targetContainer) {
        this(containerId, playerInventory, robot, robot.getId(), containerPos,
                targetContainer, targetContainer.getContainerSize());
    }

    private StasisContainerMenu(int containerId, Inventory playerInventory, RobotEntity robot,
                                int robotEntityId, BlockPos containerPos,
                                Container targetContainer, int containerSize) {
        super(ModMenus.STASIS_CONTAINER_MENU, containerId);
        this.robot = robot;
        this.robotEntityId = robotEntityId;
        this.containerPos = containerPos.immutable();
        this.targetContainer = targetContainer;
        this.containerSize = Math.max(0, Math.min(54, containerSize));

        int rows = Math.max(1, (this.containerSize + 8) / 9);
        for (int slot = 0; slot < this.containerSize; slot++) {
            int x = 8 + (slot % 9) * 18;
            int y = 18 + (slot / 9) * 18;
            addSlot(new Slot(targetContainer, slot, x, y, Slot.Section.CONTAINER));
        }

        Container robotStorage = robot == null ? new SimpleContainer(ROBOT_SIZE) : new RobotStorage(robot);
        int robotTop = 18 + rows * 18 + 34;
        for (int slot = 0; slot < ROBOT_SIZE; slot++) {
            int x = 8 + (slot % 9) * 18;
            int y = robotTop + (slot / 9) * 18;
            addSlot(new Slot(robotStorage, slot, x, y, Slot.Section.CONTAINER));
        }
    }

    public int getContainerRows() {
        return Math.max(1, (containerSize + 8) / 9);
    }

    public int getRobotTop() {
        return 18 + getContainerRows() * 18 + 34;
    }

    public int getPanelHeight() {
        return getRobotTop() + 3 * 18 + 12;
    }

    public int getRobotEntityId() {
        return robotEntityId;
    }

    public BlockPos getContainerPos() {
        return containerPos;
    }

    public int getTargetContainerSize() {
        return containerSize;
    }

    @Override
    public boolean stillValid(Player player) {
        if (robot == null) return true;
        if (!robot.isAlive() || robot.level() != player.level()
                || !StasisPodSessions.isRemoteRobot(player, robot)) return false;
        if (!(player.level() instanceof ServerLevel serverLevel) || !serverLevel.hasChunkAt(containerPos)) {
            return false;
        }
        return serverLevel.getBlockEntity(containerPos) instanceof Container current
                && current == targetContainer
                && current.getContainerSize() == containerSize;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (player instanceof ServerPlayer serverPlayer) {
            targetContainer.stopOpen(serverPlayer);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        if (slotIndex < 0 || slotIndex >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(slotIndex);
        if (!slot.hasItem()) return ItemStack.EMPTY;

        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (slotIndex < containerSize) {
            if (!moveItemStackTo(stack, containerSize, containerSize + ROBOT_SIZE, false)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(stack, 0, containerSize, true)) {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return stack.getCount() == original.getCount() ? ItemStack.EMPTY : original;
    }

    private static final class RobotStorage implements Container {
        private final RobotEntity robot;

        private RobotStorage(RobotEntity robot) {
            this.robot = robot;
        }

        @Override public int getContainerSize() { return ROBOT_SIZE; }

        @Override
        public boolean isEmpty() {
            return robot.getRobotInventory().stream().allMatch(ItemStack::isEmpty);
        }

        @Override
        public ItemStack getItem(int slot) {
            return slot < 0 || slot >= ROBOT_SIZE ? ItemStack.EMPTY : robot.getRobotInventory().get(slot);
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            if (slot < 0 || slot >= ROBOT_SIZE || amount <= 0) return ItemStack.EMPTY;
            ItemStack current = robot.getRobotInventory().get(slot);
            if (current.isEmpty()) return ItemStack.EMPTY;
            ItemStack removed = current.split(amount);
            if (current.isEmpty()) robot.getRobotInventory().set(slot, ItemStack.EMPTY);
            setChanged();
            return removed;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            if (slot < 0 || slot >= ROBOT_SIZE) return ItemStack.EMPTY;
            ItemStack current = robot.getRobotInventory().get(slot);
            robot.getRobotInventory().set(slot, ItemStack.EMPTY);
            setChanged();
            return current;
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            if (slot < 0 || slot >= ROBOT_SIZE) return;
            robot.getRobotInventory().set(slot, stack == null ? ItemStack.EMPTY : stack);
            setChanged();
        }

        @Override public int getMaxStackSize() { return 64; }
        @Override public void setChanged() {}
        @Override public boolean stillValid(Player player) { return robot.isAlive() && robot.level() == player.level(); }
        @Override public void clearContent() {
            for (int slot = 0; slot < ROBOT_SIZE; slot++) setItem(slot, ItemStack.EMPTY);
        }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) {
            return slot >= 0 && slot < ROBOT_SIZE && stack != null && !stack.isEmpty();
        }
    }
}
