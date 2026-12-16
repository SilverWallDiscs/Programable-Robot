package dev.silverwall.programmablerobot.entity;

import dev.silverwall.programmablerobot.registry.ModItems;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class RobotEntity extends PathfinderMob {
    private String mainPy = """
            print("Robot online")
            """;
    private boolean running;
    private String runtimeMessage = "IDLE";
    private final NonNullList<ItemStack> inventory = NonNullList.withSize(27, ItemStack.EMPTY);

    public RobotEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setNoAi(true);
        setNoGravity(true);
        setPersistenceRequired();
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
        output.store("robot_inventory", ItemStack.CODEC.listOf(), new ArrayList<>(inventory));
        output.store("robot_hand", ItemStack.CODEC, getRobotHand());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        mainPy = input.getStringOr("main_py", mainPy);
        List<ItemStack> saved = input.read("robot_inventory", ItemStack.CODEC.listOf()).orElse(List.of());
        for (int i = 0; i < inventory.size(); i++) {
            inventory.set(i, i < saved.size() ? saved.get(i) : ItemStack.EMPTY);
        }
        setRobotHand(input.read("robot_hand", ItemStack.CODEC).orElse(ItemStack.EMPTY));
    }

    @Override
    public ItemStack getPickResult() {
        return dev.silverwall.programmablerobot.item.RobotItem.createStack(mainPy);
    }
}
