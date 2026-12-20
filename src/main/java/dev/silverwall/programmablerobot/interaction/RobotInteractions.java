package dev.silverwall.programmablerobot.interaction;

import dev.silverwall.programmablerobot.block.ComputerBlock;
import dev.silverwall.programmablerobot.block.ComputerBlockEntity;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.network.ComputerOpenPayload;
import dev.silverwall.programmablerobot.python.RobotPythonRuntime;
import dev.silverwall.programmablerobot.registry.ModBlocks;
import dev.silverwall.programmablerobot.registry.ModSounds;
import dev.silverwall.programmablerobot.registry.ModMenus;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;

public final class RobotInteractions {
    private RobotInteractions() {}

    public static void register() {
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.PASS;
            }
            BlockPos pos = hit.getBlockPos();
            var computerState = level.getBlockState(pos);
            if (!computerState.is(ModBlocks.COMPUTER)) return InteractionResult.PASS;
            if (computerState.getValue(ComputerBlock.HALF)
                    == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER) {
                pos = pos.below();
            }
            if (!(level.getBlockEntity(pos) instanceof ComputerBlockEntity computer)) {
                return InteractionResult.PASS;
            }

            ServerLevel serverLevel = (ServerLevel) serverPlayer.level();
            level.playSound(null, pos, ModSounds.ENTER_COMPUTER, SoundSource.BLOCKS, 0.75F, 1.0F);
            RobotEntity robot = nearestAccessibleRobot(serverLevel, pos, 3.0D, serverPlayer.getUUID());
            if (robot != null) {
                robot.setLinkedComputerPos(pos);
                computer.migrateLegacyProgramTo(robot);
            }
            String status = robot == null ? "NO ROBOT CONNECTED" : robot.getRuntimeMessage();
            ServerPlayNetworking.send(serverPlayer,
                    new ComputerOpenPayload(pos, "help/info.rtf", computer.readFile("help/info.rtf"), status,
                            computer.getExplorerEntries(serverLevel, serverPlayer.getUUID())));
            return InteractionResult.SUCCESS;
        });

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!(entity instanceof RobotEntity robot)) return InteractionResult.PASS;
            if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            // Consume the click on the client; the server opens the authoritative menu.
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            if (player.isSpectator() || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.FAIL;
            }

            ItemStack held = serverPlayer.getItemInHand(hand);
            String dyeColor = getRobotDyeColor(held);
            if (dyeColor != null) {
                if (!dyeColor.equals(robot.getRobotColor())) {
                    robot.setRobotColor(dyeColor);
                    if (!serverPlayer.getAbilities().instabuild) held.shrink(1);
                }
                return InteractionResult.SUCCESS;
            }

            if (robot.hasUpgrade(dev.silverwall.programmablerobot.upgrade.RobotUpgrade.SECURITY_LOCK)) {
                if (robot.getRobotOwner() == null) robot.setRobotOwner(player.getUUID());
                if (!robot.canBeAccessedBy(player.getUUID())) return InteractionResult.FAIL;
            }

            // Shift-right-click remains the quick run/stop shortcut. It never picks up
            // or removes the robot; only the menu's Pick Up button can do that.
            if (player.isShiftKeyDown()) {
                if (robot.isRunning()) RobotPythonRuntime.stop(robot);
                else RobotPythonRuntime.start(robot);
                return InteractionResult.SUCCESS;
            }

            ModMenus.openRobotMenu(serverPlayer, robot);
            return InteractionResult.SUCCESS;
        });
    }

    private static String getRobotDyeColor(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!"minecraft".equals(itemId.getNamespace()) || !itemId.getPath().endsWith("_dye")) return null;
        String color = itemId.getPath().substring(0, itemId.getPath().length() - "_dye".length());
        return RobotEntity.isSupportedRobotColor(color) ? color : null;
    }

    /** Finds the nearest robot that the player opening RobOS is authorized to access. */
    public static RobotEntity nearestAccessibleRobot(ServerLevel level, BlockPos origin,
                                                      double radius, java.util.UUID viewerId) {
        if (level == null || origin == null || viewerId == null || radius < 0.0D) return null;
        AABB search = new AABB(origin).inflate(radius);
        Vec3 center = Vec3.atCenterOf(origin);
        return level.getEntitiesOfClass(RobotEntity.class, search,
                        entity -> entity.isAlive() && entity.canBeAccessedBy(viewerId)
                                && entity.distanceToSqr(center) <= radius * radius).stream()
                .min(Comparator.comparingDouble(entity -> entity.distanceToSqr(center)))
                .orElse(null);
    }

    public static RobotEntity nearestRobot(ServerLevel level, BlockPos origin, double radius) {
        AABB search = new AABB(origin).inflate(radius);
        Vec3 center = Vec3.atCenterOf(origin);
        return level.getEntitiesOfClass(RobotEntity.class, search,
                        entity -> entity.isAlive() && entity.distanceToSqr(center) <= radius * radius).stream()
                .min(Comparator.comparingDouble(entity -> entity.distanceToSqr(center)))
                .orElse(null);
    }
}
