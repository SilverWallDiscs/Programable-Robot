package dev.silverwall.programmablerobot.menu;

import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.python.RobotPythonRuntime;
import dev.silverwall.programmablerobot.registry.ModMenus;
import dev.silverwall.programmablerobot.remote.StasisPodSessions;
import dev.silverwall.programmablerobot.upgrade.RobotUpgrade;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Server-authoritative robot storage.
 * 0-26: robot inventory, 27: equipped hand, 28-33: upgrade sockets.
 */
public final class RobotMenu extends AbstractContainerMenu {
    public static final int ROBOT_INVENTORY_SIZE = 27;
    public static final int EQUIPPED_SLOT = 27;
    public static final int UPGRADE_SLOT_START = 28;
    public static final int UPGRADE_SLOT_COUNT = 6;
    public static final int ROBOT_STORAGE_SIZE = 34;

    public static final int PICK_UP_BUTTON = 0;
    public static final int TOGGLE_RUN_BUTTON = 1;
    public static final int EXIT_CONTROL_BUTTON = 2;

    private final RobotEntity robot;
    private final int robotEntityId;
    private final boolean remoteMode;
    private final int[] clientInfo = new int[3];

    // Client constructor: the slot contents arrive through vanilla menu sync.
    public RobotMenu(int containerId, Inventory playerInventory, RobotMenuData data) {
        this(containerId, playerInventory, null, data.entityId(), data.remoteMode());
    }

    // Server constructor: slots are backed by the live RobotEntity.
    public RobotMenu(int containerId, Inventory playerInventory, RobotEntity robot) {
        this(containerId, playerInventory, robot, robot.getId(), false);
    }

    public RobotMenu(int containerId, Inventory playerInventory, RobotEntity robot, boolean remoteMode) {
        this(containerId, playerInventory, robot, robot.getId(), remoteMode);
    }

    private RobotMenu(int containerId, Inventory playerInventory, RobotEntity robot,
                      int robotEntityId, boolean remoteMode) {
        super(ModMenus.ROBOT_MENU, containerId);
        this.robot = robot;
        this.robotEntityId = robotEntityId;
        this.remoteMode = remoteMode;
        Container storage = robot == null ? new SimpleContainer(ROBOT_STORAGE_SIZE) : new RobotStorage(robot);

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

        // The player body stays in the pod; a remote session exposes only robot storage.
        if (!remoteMode) {
            // The player inventory has its own lower panel, visually distinct from robot storage.
            addStandardInventorySlots(playerInventory, 17, 194);
        }

        // Running state and battery are synchronized separately from the entity
        // because they are server-owned values, not vanilla entity metadata.
        addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return robot == null ? clientInfo[0] : (robot.isRunning() ? 1 : 0);
            }

            @Override
            public void set(int value) {
                clientInfo[0] = value;
            }
        });
        addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return robot == null ? clientInfo[1] : robot.getBatteryLevel();
            }

            @Override
            public void set(int value) {
                clientInfo[1] = Math.max(0, Math.min(250, value));
            }
        });
        addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return robot == null ? clientInfo[2] : robot.getBatteryCapacity();
            }

            @Override
            public void set(int value) {
                clientInfo[2] = Math.max(100, Math.min(250, value));
            }
        });
    }

    public int getRobotEntityId() {
        return robotEntityId;
    }

    public boolean isRemoteMode() {
        return remoteMode;
    }

    /**
     * The remote menu has no player inventory slots. Number keys must never swap
     * a robot slot with the hidden player's hotbar; Q must drop from the robot.
     */
    @Override
    public void clicked(int slotIndex, int buttonNum, ContainerInput containerInput, Player player) {
        if (remoteMode && containerInput == ContainerInput.SWAP) return;

        // Releasing a carried stack outside the remote inventory normally calls
        // player.drop(), which belongs to the real player standing in the pod.
        // Consume that click here and spawn the item beside the robot instead.
        if (remoteMode && slotIndex == -999 && containerInput == ContainerInput.PICKUP) {
            if (robot == null || (buttonNum != 0 && buttonNum != 1)
                    || !(robot.level() instanceof ServerLevel serverLevel)) return;

            ItemStack carried = getCarried();
            if (carried.isEmpty()) return;

            ItemStack droppedStack = buttonNum == 0 ? carried.copy() : carried.copyWithCount(1);
            ItemStack remainingStack = buttonNum == 0 ? ItemStack.EMPTY : carried.copy();
            if (buttonNum == 1) remainingStack.shrink(1);

            if (!dropFromRobot(droppedStack)) return;
            setCarried(remainingStack);
            return;
        }

        if (remoteMode && containerInput == ContainerInput.THROW) {
            if (robot == null || slotIndex < 0 || slotIndex >= ROBOT_STORAGE_SIZE
                    || !(robot.level() instanceof ServerLevel serverLevel)) return;

            Slot slot = slots.get(slotIndex);
            if (!slot.hasItem() || !slot.mayPickup(player)) return;

            int amount = buttonNum == 0 ? 1 : slot.getItem().getCount();
            ItemStack droppedStack = slot.getItem().copyWithCount(amount);
            if (!dropFromRobot(droppedStack)) return;
            slot.safeTake(amount, Integer.MAX_VALUE, player);
            return;
        }

        super.clicked(slotIndex, buttonNum, containerInput, player);
        if (robot != null && robot.hasUpgrade(RobotUpgrade.SECURITY_LOCK)
                && robot.getRobotOwner() == null && player instanceof ServerPlayer serverPlayer) {
            robot.setRobotOwner(serverPlayer.getUUID());
        }
    }

    /**
     * Creates a vanilla-style thrown item using the robot's eye position and
     * look rotation, rather than the pod occupant's frozen player body.
     */
    private boolean dropFromRobot(ItemStack stack) {
        if (robot == null || stack.isEmpty() || !(robot.level() instanceof ServerLevel serverLevel)) {
            return false;
        }

        ItemEntity dropped = robot.createItemStackToDrop(stack, false, true);
        return dropped != null && serverLevel.addFreshEntity(dropped);
    }

    public boolean isRobotRunning() {
        return clientInfo[0] != 0;
    }

    public int getRobotBatteryLevel() {
        return Math.max(0, Math.min(250, clientInfo[1]));
    }

    public int getRobotBatteryCapacity() {
        return Math.max(100, Math.min(250, clientInfo[2]));
    }

    @Override
    public boolean stillValid(Player player) {
        return robot == null || (robot.isAlive() && robot.level() == player.level()
                && robot.isRobotMenuOwner(player.getUUID())
                && (remoteMode ? StasisPodSessions.isRemoteRobot(player, robot)
                        : player.distanceToSqr(robot) <= 64.0D));
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        if (slotIndex < 0 || slotIndex >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(slotIndex);
        if (!slot.hasItem()) return ItemStack.EMPTY;

        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (slotIndex < ROBOT_STORAGE_SIZE) {
            if (!moveItemStackTo(stack, ROBOT_STORAGE_SIZE, slots.size(), true)) return ItemStack.EMPTY;
        } else {
            // Shift-transfer from the player's inventory fills only the robot's
            // normal storage, never its hand or future upgrade sockets.
            if (!moveItemStackTo(stack, 0, ROBOT_INVENTORY_SIZE, false)) return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return stack.getCount() == original.getCount() ? ItemStack.EMPTY : original;
    }

    @Override
    public boolean clickMenuButton(Player player, int buttonId) {
        if (robot == null || !stillValid(player) || !(player instanceof ServerPlayer serverPlayer)) return false;

        if (remoteMode && buttonId == EXIT_CONTROL_BUTTON) {
            StasisPodSessions.returnToPod(serverPlayer, true);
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
        // Robot items are unstackable, so add() either inserts the complete item or
        // leaves it intact for a single world drop. Never drop a second full copy.
        if (!serverPlayer.getInventory().add(robotItem)) {
            ItemEntity dropped = new ItemEntity(
                    level, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(), robotItem
            );
            dropped.setDefaultPickUpDelay();
            level.addFreshEntity(dropped);
        }
        robot.releaseChunkAnchorsForRemoval();
        robot.discard();
        return true;
    }

    @Override
    public void removed(Player player) {
        // Vanilla returns a carried stack to the real player's inventory when a
        // menu closes. In remote mode, throw it from the robot before that happens.
        if (remoteMode && player instanceof ServerPlayer) {
            ItemStack carried = getCarried();
            if (!carried.isEmpty() && dropFromRobot(carried.copy())) {
                setCarried(ItemStack.EMPTY);
            }
        }
        super.removed(player);
        if (robot != null) robot.releaseRobotMenu(player.getUUID());
    }

    private static final class RobotStorage implements Container {
        private final RobotEntity robot;

        private RobotStorage(RobotEntity robot) {
            this.robot = robot;
        }

        @Override
        public int getContainerSize() {
            return ROBOT_STORAGE_SIZE;
        }

        @Override
        public boolean isEmpty() {
            for (int slot = 0; slot < ROBOT_STORAGE_SIZE; slot++) {
                if (!getItem(slot).isEmpty()) return false;
            }
            return true;
        }

        @Override
        public ItemStack getItem(int slot) {
            if (slot < 0 || slot >= ROBOT_STORAGE_SIZE) return ItemStack.EMPTY;
            if (slot < ROBOT_INVENTORY_SIZE) return robot.getRobotInventory().get(slot);
            if (slot == EQUIPPED_SLOT) return robot.getRobotHand();
            return robot.getRobotUpgrades().get(slot - UPGRADE_SLOT_START);
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            ItemStack current = getItem(slot);
            if (current.isEmpty() || amount <= 0) return ItemStack.EMPTY;
            int count = Math.min(amount, current.getCount());
            ItemStack removed = current.split(count);
            if (current.isEmpty()) setItem(slot, ItemStack.EMPTY);
            setChanged();
            return removed;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            ItemStack current = getItem(slot);
            if (current.isEmpty()) return ItemStack.EMPTY;
            ItemStack removed = current.copy();
            setItem(slot, ItemStack.EMPTY);
            return removed;
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            if (slot < 0 || slot >= ROBOT_STORAGE_SIZE) return;
            ItemStack safe = stack == null ? ItemStack.EMPTY : stack;
            if (slot >= UPGRADE_SLOT_START && !safe.isEmpty()) {
                safe = safe.copyWithCount(1);
            } else if (!safe.isEmpty() && safe.getCount() > safe.getMaxStackSize()) {
                safe = safe.copyWithCount(safe.getMaxStackSize());
            }

            if (slot < ROBOT_INVENTORY_SIZE) robot.getRobotInventory().set(slot, safe);
            else if (slot == EQUIPPED_SLOT) robot.setRobotHand(safe);
            else robot.setRobotUpgrade(slot - UPGRADE_SLOT_START, safe);
            setChanged();
        }

        @Override
        public int getMaxStackSize() {
            return 64;
        }

        @Override
        public void setChanged() {
            // Entity-owned storage is persisted through RobotEntity's regular NBT save path.
        }

        @Override
        public boolean stillValid(Player player) {
            return robot.isAlive() && robot.level() == player.level()
                    && player.distanceToSqr(robot) <= 64.0D;
        }

        @Override
        public void clearContent() {
            for (int slot = 0; slot < ROBOT_STORAGE_SIZE; slot++) setItem(slot, ItemStack.EMPTY);
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            if (slot < 0 || slot >= ROBOT_STORAGE_SIZE || stack == null || stack.isEmpty()) return false;
            return slot < UPGRADE_SLOT_START || RobotUpgrade.isUpgradeItem(stack);
        }
    }
}
