package dev.silverwall.programmablerobot.network;

import dev.silverwall.programmablerobot.block.ComputerBlockEntity;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.interaction.RobotInteractions;
import dev.silverwall.programmablerobot.python.RobotPythonRuntime;
import dev.silverwall.programmablerobot.registry.ModBlocks;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

public final class RobotNetworking {
    private RobotNetworking() {}

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(ComputerOpenPayload.TYPE, ComputerOpenPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ComputerActionPayload.TYPE, ComputerActionPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(ComputerActionPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            ServerLevel level = (ServerLevel) player.level();
            BlockPos pos = payload.pos();

            if (player.distanceToSqr(Vec3.atCenterOf(pos)) > 8.0D * 8.0D ||
                    !level.hasChunkAt(pos) ||
                    !level.getBlockState(pos).is(ModBlocks.COMPUTER) ||
                    !(level.getBlockEntity(pos) instanceof ComputerBlockEntity computer)) {
                return;
            }

            String action = payload.action();
            String file = payload.file();
            if (action.equals("open")) {
                RobotEntity connectedRobot = RobotInteractions.nearestRobot(level, pos, 12.0D);
                String content;
                if (file.equals("robot/main.py")) {
                    content = computer.getMainPy();
                } else if (file.equals("info.txt")) {
                    content = ComputerBlockEntity.INFO_TEXT;
                } else if (file.equals("logs/latest.log")) {
                    content = connectedRobot == null
                            ? computer.getLogs()
                            : connectedRobot.getLogs();
                    if (content.isBlank()) content = "No robot logs yet. Run a Python program to create logs.";
                } else {
                    return;
                }
                String status = connectedRobot == null ? "NO ROBOT CONNECTED" : connectedRobot.getRuntimeMessage();
                ServerPlayNetworking.send(player, new ComputerOpenPayload(pos, file, content, status));
                return;
            }

            if (payload.code().length() > 32_768 || !file.equals("robot/main.py")) {
                return;
            }
            if (!action.equals("save") && !action.equals("run") && !action.equals("stop")) {
                return;
            }

            computer.setMainPy(payload.code());
            RobotEntity robot = RobotInteractions.nearestRobot(level, pos, 12.0D);
            if (robot != null) {
                robot.setLinkedComputerPos(pos);
                robot.setMainPy(payload.code());
                if (action.equals("run")) {
                    RobotPythonRuntime.start(robot);
                } else if (action.equals("stop")) {
                    RobotPythonRuntime.stop(robot);
                }
            }

            String status = robot == null ? "NO ROBOT CONNECTED" : robot.getRuntimeMessage();
            ServerPlayNetworking.send(player,
                    new ComputerOpenPayload(pos, "robot/main.py", computer.getMainPy(), status));
        });
    }
}
