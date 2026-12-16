package dev.silverwall.programmablerobot.entity;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class RobotEntity extends PathfinderMob {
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
    protected void registerGoals() {
        // Robot movement is controlled exclusively by its Python program.
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) {
            setDeltaMovement(Vec3.ZERO);
            fallDistance = 0.0F;
            pickupNearbyItems();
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
                mainPy, logs, getCustomName() == null ? null : getCustomName().getString(), getProgramFiles());
    }
}
