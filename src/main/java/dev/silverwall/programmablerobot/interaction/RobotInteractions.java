package dev.silverwall.programmablerobot.interaction;

import dev.silverwall.programmablerobot.block.ComputerBlock;
import dev.silverwall.programmablerobot.block.ComputerBlockEntity;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.item.RobotItem;
import dev.silverwall.programmablerobot.network.ComputerOpenPayload;
import dev.silverwall.programmablerobot.python.RobotPythonRuntime;
import dev.silverwall.programmablerobot.registry.ModBlocks;
import dev.silverwall.programmablerobot.registry.ModSounds;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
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
            RobotEntity robot = nearestRobot(serverLevel, pos, 3.0D);
            if (robot != null) {
                robot.setLinkedComputerPos(pos);
                computer.migrateLegacyProgramTo(robot);
            }
            String status = robot == null ? "NO ROBOT CONNECTED" : robot.getRuntimeMessage();
            ServerPlayNetworking.send(serverPlayer,
                    new ComputerOpenPayload(pos, "config/info.txt", computer.readFile("config/info.txt"), status,
                            computer.getExplorerEntries(serverLevel)));
            return InteractionResult.SUCCESS;
        });

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!(entity instanceof RobotEntity robot)) return InteractionResult.PASS;
            if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            // SUCCESS on the client consumes the click and sends the interaction packet.
            // Returning PASS client-side would prevent the server toggle from ever running.
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            if (player.isSpectator()) return InteractionResult.FAIL;

            if (player.isShiftKeyDown()) {
                RobotPythonRuntime.stop(robot);
                ItemStack robotItem = RobotItem.createStack(
                        robot.getMainPy(), robot.getLogs(),
                        robot.getCustomName() == null ? null : robot.getCustomName().getString(),
                        robot.getProgramFiles(), robot.getRobotInventory(), robot.getRobotHand(),
                        robot.level().registryAccess(), robot.getProgramDirectories(), robot.getBatteryLevel());
                if (!player.getInventory().add(robotItem)) {
                    ServerLevel serverLevel = (ServerLevel) player.level();
                    serverLevel.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(
                            serverLevel, player.getX(), player.getY(), player.getZ(), robotItem));
                }
                robot.discard();
                return InteractionResult.SUCCESS;
            }

            if (robot.isRunning()) {
                RobotPythonRuntime.stop(robot);
            } else {
                RobotPythonRuntime.start(robot);
            }
            return InteractionResult.SUCCESS;
        });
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
