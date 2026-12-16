package dev.silverwall.programmablerobot.item;

import dev.silverwall.programmablerobot.block.ComputerBlockEntity;
import dev.silverwall.programmablerobot.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import dev.silverwall.programmablerobot.entity.RobotEntity;

public final class RobotItem extends Item {
    private static final String PROGRAM_KEY = "main_py";

    public RobotItem(Properties properties) {
        super(properties);
    }

    public static ItemStack createStack(String program) {
        ItemStack stack = new ItemStack(dev.silverwall.programmablerobot.registry.ModItems.ROBOT);
        CompoundTag tag = new CompoundTag();
        tag.putString(PROGRAM_KEY, program == null ? ComputerBlockEntity.DEFAULT_PROGRAM :
                program.substring(0, Math.min(program.length(), 32_768)));
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    public static String getProgram(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) {
            return ComputerBlockEntity.DEFAULT_PROGRAM;
        }
        return data.copyTag().getString(PROGRAM_KEY).orElse(ComputerBlockEntity.DEFAULT_PROGRAM);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.PASS;
        }

        BlockPos spawnPos = context.getClickedPos().relative(context.getClickedFace());
        if (!level.getBlockState(spawnPos).getCollisionShape(level, spawnPos).isEmpty()) {
            return InteractionResult.FAIL;
        }

        RobotEntity robot = ModEntities.ROBOT.create(serverLevel, net.minecraft.world.entity.EntitySpawnReason.SPAWN_ITEM_USE);
        if (robot == null) {
            return InteractionResult.FAIL;
        }

        robot.setPos(spawnPos.getX() + 0.5D, spawnPos.getY(), spawnPos.getZ() + 0.5D);
        robot.setYRot(context.getHorizontalDirection().toYRot());
        robot.setYHeadRot(context.getHorizontalDirection().toYRot());
        robot.setMainPy(getProgram(context.getItemInHand()));
        serverLevel.addFreshEntity(robot);

        if (context.getPlayer() == null || !context.getPlayer().getAbilities().instabuild) {
            context.getItemInHand().shrink(1);
        }
        return InteractionResult.SUCCESS;
    }
}
