package dev.silverwall.programmablerobot.item;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import dev.silverwall.programmablerobot.block.ComputerBlockEntity;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.registry.ModEntities;
import java.lang.reflect.Type;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;

public final class RobotItem extends Item {
    private static final String PROGRAM_KEY = "main_py";
    private static final String LOGS_KEY = "robot_logs";
    private static final String NAME_KEY = "robot_name";
    private static final String FILES_KEY = "robot_program_files";
    private static final Gson GSON = new Gson();
    private static final Type FILES_TYPE = new TypeToken<LinkedHashMap<String, String>>() {}.getType();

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
            tag.putString(NAME_KEY, robotName.substring(0, Math.min(robotName.length(), 32)));
        }
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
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

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel serverLevel)) return InteractionResult.PASS;

        BlockPos spawnPos = context.getClickedPos().relative(context.getClickedFace());
        if (!level.getBlockState(spawnPos).getCollisionShape(level, spawnPos).isEmpty()) {
            return InteractionResult.FAIL;
        }

        RobotEntity robot = ModEntities.ROBOT.create(serverLevel, net.minecraft.world.entity.EntitySpawnReason.SPAWN_ITEM_USE);
        if (robot == null) return InteractionResult.FAIL;

        robot.setPos(spawnPos.getX() + 0.5D, spawnPos.getY(), spawnPos.getZ() + 0.5D);
        robot.setYRot(context.getHorizontalDirection().toYRot());
        robot.setYHeadRot(context.getHorizontalDirection().toYRot());
        ItemStack held = context.getItemInHand();
        robot.setMainPy(getProgram(held));
        robot.setProgramFiles(getProgramFiles(held));
        robot.setLogs(getLogs(held));
        robot.setRobotName(getRobotName(held));
        serverLevel.addFreshEntity(robot);

        if (context.getPlayer() == null || !context.getPlayer().getAbilities().instabuild) {
            held.shrink(1);
        }
        return InteractionResult.SUCCESS;
    }
}
