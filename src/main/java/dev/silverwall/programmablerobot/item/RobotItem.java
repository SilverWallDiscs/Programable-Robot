package dev.silverwall.programmablerobot.item;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import dev.silverwall.programmablerobot.block.ComputerBlockEntity;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.registry.ModEntities;
import dev.silverwall.programmablerobot.upgrade.RobotUpgrade;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;

public final class RobotItem extends Item {
    private static final String PROGRAM_KEY = "main_py";
    private static final String LOGS_KEY = "robot_logs";
    private static final String NAME_KEY = "robot_name";
    private static final String FILES_KEY = "robot_program_files";
    private static final String INVENTORY_KEY = "robot_inventory";
    private static final String HAND_KEY = "robot_hand";
    private static final String UPGRADES_KEY = "robot_upgrades";
    private static final String COLOR_KEY = "robot_color";
    private static final String OWNER_KEY = "robot_owner";
    private static final String DIRECTORIES_KEY = "robot_program_dirs";
    private static final Gson GSON = new Gson();
    private static final Type FILES_TYPE = new TypeToken<LinkedHashMap<String, String>>() {}.getType();
    private static final Type DIRECTORIES_TYPE = new TypeToken<LinkedHashSet<String>>() {}.getType();
    private static final Set<String> DEFAULT_DIRECTORIES = Set.of("modules", "config", "logs");

    public RobotItem(Properties properties) {
        super(properties);
    }

    public static ItemStack createStack(String program) {
        return createStack(program, "", null);
    }

    public static ItemStack createStack(String program, String logs, String robotName) {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("robot/main.py", program == null ? ComputerBlockEntity.DEFAULT_PROGRAM : program);
        return createStack(program, logs, robotName, files);
    }

    public static ItemStack createStack(String program, String logs, String robotName,
                                        Map<String, String> files) {
        ItemStack stack = new ItemStack(dev.silverwall.programmablerobot.registry.ModItems.ROBOT);
        CompoundTag tag = new CompoundTag();
        tag.putString(PROGRAM_KEY, program == null ? ComputerBlockEntity.DEFAULT_PROGRAM :
                program.substring(0, Math.min(program.length(), 32_768)));
        tag.putString(LOGS_KEY, logs == null ? "" : logs.substring(0, Math.min(logs.length(), 30_000)));
        tag.putString(FILES_KEY, GSON.toJson(files == null ? Map.of() : files));
        if (robotName != null && !robotName.isBlank()) {
            String safeName = robotName.substring(0, Math.min(robotName.length(), 32));
            tag.putString(NAME_KEY, safeName);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal(safeName));
        }
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(
                List.of(), List.of(), List.of(RobotEntity.DEFAULT_ROBOT_COLOR), List.of()));
        return stack;
    }

    public static String getProgram(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) return ComputerBlockEntity.DEFAULT_PROGRAM;
        return data.copyTag().getString(PROGRAM_KEY).orElse(ComputerBlockEntity.DEFAULT_PROGRAM);
    }

    public static String getLogs(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) return "";
        return data.copyTag().getString(LOGS_KEY).orElse("");
    }

    public static String getRobotName(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) return "";
        return data.copyTag().getString(NAME_KEY).orElse("");
    }

    public static UUID getRobotOwner(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) return null;
        String raw = data.copyTag().getString(OWNER_KEY).orElse("");
        try { return raw.isBlank() ? null : UUID.fromString(raw); }
        catch (IllegalArgumentException ignored) { return null; }
    }

    public static void setRobotOwner(ItemStack stack, UUID owner) {
        if (stack == null || stack.isEmpty()) return;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = data == null ? new CompoundTag() : data.copyTag();
        if (owner == null) tag.remove(OWNER_KEY);
        else tag.putString(OWNER_KEY, owner.toString());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    public static String getRobotColor(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) return RobotEntity.DEFAULT_ROBOT_COLOR;
        return RobotEntity.normalizeRobotColor(data.copyTag().getString(COLOR_KEY).orElse(RobotEntity.DEFAULT_ROBOT_COLOR));
    }

    public static Map<String, String> getProgramFiles(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) return Map.of();
        try {
            Map<String, String> files = GSON.fromJson(data.copyTag().getString(FILES_KEY).orElse("{}"), FILES_TYPE);
            return files == null ? Map.of() : files;
        } catch (RuntimeException exception) {
            return Map.of();
        }
    }

    /**
     * Creates a portable robot item that also serializes every inventory slot
     * and the robot's held stack using the world's item registries.
     */
    public static ItemStack createStack(String program, String logs, String robotName,
                                        Map<String, String> files, List<ItemStack> inventory,
                                        ItemStack hand, HolderLookup.Provider registries) {
        return createStack(program, logs, robotName, files, inventory, hand, registries, DEFAULT_DIRECTORIES);
    }

    public static ItemStack createStack(String program, String logs, String robotName,
                                        Map<String, String> files, List<ItemStack> inventory,
                                        ItemStack hand, HolderLookup.Provider registries,
                                        Set<String> directories) {
        return createStack(program, logs, robotName, files, inventory, hand, registries, directories, 100);
    }

    public static ItemStack createStack(String program, String logs, String robotName,
                                        Map<String, String> files, List<ItemStack> inventory,
                                        ItemStack hand, HolderLookup.Provider registries,
                                        Set<String> directories, int battery) {
        return createStack(program, logs, robotName, files, inventory, hand, registries,
                directories, battery, List.of());
    }

    public static ItemStack createStack(String program, String logs, String robotName,
                                        Map<String, String> files, List<ItemStack> inventory,
                                        ItemStack hand, HolderLookup.Provider registries,
                                        Set<String> directories, int battery, List<ItemStack> upgrades) {
        return createStack(program, logs, robotName, files, inventory, hand, registries,
                directories, battery, upgrades, RobotEntity.DEFAULT_ROBOT_COLOR);
    }

    public static ItemStack createStack(String program, String logs, String robotName,
                                        Map<String, String> files, List<ItemStack> inventory,
                                        ItemStack hand, HolderLookup.Provider registries,
                                        Set<String> directories, int battery, List<ItemStack> upgrades,
                                        String robotColor) {
        ItemStack stack = createStack(program, logs, robotName, files);
        CompoundTag tag = stack.get(DataComponents.CUSTOM_DATA).copyTag();
        tag.putString(DIRECTORIES_KEY, GSON.toJson(directories == null ? DEFAULT_DIRECTORIES : directories));
        int batteryCapacity = RobotUpgrade.hasUpgrade(upgrades, RobotUpgrade.EXTENDED_BATTERY) ? 250 : 100;
        tag.putInt("robot_battery_capacity", batteryCapacity);
        tag.putInt("robot_battery", Math.max(1, Math.min(batteryCapacity, battery)));
        String safeColor = RobotEntity.normalizeRobotColor(robotColor);
        tag.putString(COLOR_KEY, safeColor);
        stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(
                List.of(), List.of(), List.of(safeColor), List.of()));
        RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, registries);

        tag.put(INVENTORY_KEY, encodeSlotStorage(inventory, 27, ops, false));
        ItemStack.CODEC.encodeStart(ops, hand == null ? ItemStack.EMPTY : hand.copy())
                .result().ifPresent(encoded -> tag.put(HAND_KEY, encoded));

        tag.put(UPGRADES_KEY, encodeSlotStorage(upgrades, 6, ops, true));

        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    public static List<ItemStack> getRobotUpgrades(ItemStack stack, HolderLookup.Provider registries) {
        return getStoredSlots(stack, UPGRADES_KEY, 6, registries, true);
    }

    public static int getBatteryLevel(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) return 100;
        int capacity = Math.max(100, Math.min(250, data.copyTag().getInt("robot_battery_capacity").orElse(100)));
        return Math.max(1, Math.min(capacity, data.copyTag().getInt("robot_battery").orElse(100)));
    }

    public static Set<String> getProgramDirectories(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) return DEFAULT_DIRECTORIES;
        try {
            Set<String> dirs = GSON.fromJson(
                    data.copyTag().getString(DIRECTORIES_KEY).orElse("[]"), DIRECTORIES_TYPE);
            return dirs == null ? DEFAULT_DIRECTORIES : dirs;
        } catch (RuntimeException exception) {
            return DEFAULT_DIRECTORIES;
        }
    }

    public static List<ItemStack> getRobotInventory(ItemStack stack, HolderLookup.Provider registries) {
        return getStoredSlots(stack, INVENTORY_KEY, 27, registries, false);
    }

    /**
     * Empty ItemStacks are intentionally omitted. Serializing a full list containing
     * many EMPTY values can make ItemStack.CODEC.listOf() fail as a whole, silently
     * dropping every occupied inventory slot from the portable robot item.
     *
     * The compound is indexed by slot number, so empty spaces are preserved without
     * asking ItemStack.CODEC to encode EMPTY values. The decoder below also accepts
     * the previous list format for items created by older mod versions.
     */
    private static CompoundTag encodeSlotStorage(List<ItemStack> slots, int size,
                                                  RegistryOps<Tag> ops, boolean singleStack) {
        CompoundTag encoded = new CompoundTag();
        for (int slot = 0; slot < size; slot++) {
            ItemStack item = slots != null && slot < slots.size() ? slots.get(slot) : ItemStack.EMPTY;
            if (item == null || item.isEmpty()) continue;

            ItemStack saved = singleStack ? item.copyWithCount(1) : item.copy();
            String slotKey = Integer.toString(slot);
            ItemStack.CODEC.encodeStart(ops, saved).result()
                    .ifPresent(value -> encoded.put(slotKey, value));
        }
        return encoded;
    }

    private static List<ItemStack> getStoredSlots(ItemStack stack, String key, int size,
                                                    HolderLookup.Provider registries,
                                                    boolean singleStack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) return List.of();
        Tag encoded = data.copyTag().get(key);
        if (encoded == null) return List.of();

        try {
            RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, registries);
            List<ItemStack> restored = new ArrayList<>(size);
            for (int slot = 0; slot < size; slot++) restored.add(ItemStack.EMPTY);

            if (encoded instanceof CompoundTag indexed) {
                for (int slot = 0; slot < size; slot++) {
                    Tag storedStack = indexed.get(Integer.toString(slot));
                    if (storedStack == null) continue;
                    ItemStack item = ItemStack.CODEC.parse(ops, storedStack)
                            .result().orElse(ItemStack.EMPTY);
                    if (singleStack && !item.isEmpty()) item = item.copyWithCount(1);
                    restored.set(slot, item);
                }
                return restored;
            }

            // Backwards compatibility with the previous dense list representation.
            List<ItemStack> legacy = ItemStack.CODEC.listOf().parse(ops, encoded)
                    .result().orElse(List.of());
            for (int slot = 0; slot < Math.min(size, legacy.size()); slot++) {
                ItemStack item = legacy.get(slot);
                if (singleStack && !item.isEmpty()) item = item.copyWithCount(1);
                restored.set(slot, item);
            }
            return restored;
        } catch (RuntimeException exception) {
            return List.of();
        }
    }

    public static ItemStack getRobotHand(ItemStack stack, HolderLookup.Provider registries) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) return ItemStack.EMPTY;
        Tag encoded = data.copyTag().get(HAND_KEY);
        if (encoded == null) return ItemStack.EMPTY;
        try {
            RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, registries);
            return ItemStack.CODEC.parse(ops, encoded).result().orElse(ItemStack.EMPTY);
        } catch (RuntimeException exception) {
            return ItemStack.EMPTY;
        }
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel serverLevel)) return InteractionResult.PASS;

        ItemStack held = context.getItemInHand();
        if (held.isEmpty() || held.getItem() != this) return InteractionResult.FAIL;

        BlockPos spawnPos = context.getClickedPos().relative(context.getClickedFace());
        if (!level.getBlockState(spawnPos).getCollisionShape(level, spawnPos).isEmpty()) {
            return InteractionResult.FAIL;
        }

        RobotEntity robot = ModEntities.ROBOT.create(serverLevel, net.minecraft.world.entity.EntitySpawnReason.SPAWN_ITEM_USE);
        if (robot == null) return InteractionResult.FAIL;

        robot.setPos(spawnPos.getX() + 0.5D, spawnPos.getY(), spawnPos.getZ() + 0.5D);
        robot.setYRot(context.getHorizontalDirection().toYRot());
        robot.setYHeadRot(context.getHorizontalDirection().toYRot());
        robot.setMainPy(getProgram(held));
        robot.setProgramFiles(getProgramFiles(held));
        robot.setProgramDirectories(getProgramDirectories(held));
        robot.setLogs(getLogs(held));
        robot.setRobotName(getRobotName(held));
        List<ItemStack> savedInventory = getRobotInventory(held, serverLevel.registryAccess());
        for (int slot = 0; slot < Math.min(robot.getRobotInventory().size(), savedInventory.size()); slot++) {
            robot.getRobotInventory().set(slot, savedInventory.get(slot).copy());
        }
        robot.setRobotHand(getRobotHand(held, serverLevel.registryAccess()));
        List<ItemStack> savedUpgrades = getRobotUpgrades(held, serverLevel.registryAccess());
        for (int slot = 0; slot < Math.min(robot.getRobotUpgrades().size(), savedUpgrades.size()); slot++) {
            ItemStack upgrade = savedUpgrades.get(slot);
            robot.setRobotUpgrade(slot, upgrade);
        }
        robot.setRobotColor(getRobotColor(held));
        UUID owner = getRobotOwner(held);
        if (owner == null && context.getPlayer() != null) owner = context.getPlayer().getUUID();
        robot.setRobotOwner(owner);
        robot.setBatteryLevel(getBatteryLevel(held));
        // Only consume the portable item after the entity was accepted by the world.
        if (!serverLevel.addFreshEntity(robot)) return InteractionResult.FAIL;

        if (context.getPlayer() != null && !context.getPlayer().getAbilities().instabuild) {
            held.shrink(1);
        }
        return InteractionResult.SUCCESS;
    }
}
