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
        PayloadTypeRegistry.clientboundPlay().register(ComputerDiagnosticPayload.TYPE, ComputerDiagnosticPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ComputerActionPayload.TYPE, ComputerActionPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(ComputerActionPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            ServerLevel level = (ServerLevel) player.level();
            BlockPos pos = payload.pos();

            if (player.distanceToSqr(Vec3.atCenterOf(pos)) > 8.0D * 8.0D ||
                    !level.hasChunkAt(pos) ||
                    !level.getBlockState(pos).is(ModBlocks.COMPUTER) ||
                    !(level.getBlockEntity(pos) instanceof ComputerBlockEntity computer)) return;

            String action = payload.action();
            String file = payload.file();
            RobotEntity robot = RobotInteractions.nearestRobot(level, pos, 12.0D);

            if (action.equals("open")) {
                String content = computer.readFile(file);
                if (content == null) return;
                if (file.equals("logs/latest.log") && robot != null && !robot.getLogs().isBlank()) {
                    content = robot.getLogs();
                }
                send(player, computer, file, content, status(robot));
                return;
            }

            if (action.equals("save")) {
                if (payload.code().length() > 32_768 || !computer.saveFile(file, payload.code())) return;
                if (file.equals("robot/main.py") && robot != null) robot.setMainPy(payload.code());
                send(player, computer, file, computer.readFile(file), status(robot));
                if (file.endsWith(".py")) {
                    RobotPythonRuntime.validateSyntax(level, player, computer, file, payload.code());
                } else {
                    sendDiagnostic(player, pos, file, 0, "", payload.code().hashCode());
                }
                return;
            }

            if (action.equals("run")) {
                if (!file.equals("robot/main.py") || payload.code().length() > 32_768 ||
                        !computer.saveFile(file, payload.code())) return;
                if (robot != null && robot.isRunning()) {
                    send(player, computer, file, computer.getMainPy(), "ALREADY RUNNING");
                    return;
                }

                computer.clearLogs();
                if (robot == null) {
                    computer.appendLog("[RUN] No robot connected.");
                    send(player, computer, file, computer.getMainPy(), "NO ROBOT CONNECTED");
                    return;
                }
                robot.setLogs("");
                robot.appendLog("[RUN] Program started.");
                computer.appendLog("[RUN] Program started.");
                robot.setLinkedComputerPos(pos);
                robot.setProgramFiles(computer.getFiles());
                robot.setMainPy(computer.getMainPy());
                RobotPythonRuntime.start(robot);
                send(player, computer, file, computer.getMainPy(), robot.getRuntimeMessage());
                return;
            }

            if (action.equals("stop")) {
                if (robot != null) RobotPythonRuntime.stop(robot);
                send(player, computer, "robot/main.py", computer.getMainPy(), status(robot));
                return;
            }

            String activeFile = payload.code();
            if (activeFile == null || activeFile.length() > 128 || computer.readFile(activeFile) == null) {
                activeFile = "robot/main.py";
            }

            if (action.equals("create_file")) {
                String newPath = withDefaultExtension(file, true);
                if (newPath == null || !computer.createFile(newPath)) return;
                send(player, computer, newPath, computer.readFile(newPath), "CREATED " + newPath);
                return;
            }

            if (action.equals("create_dir")) {
                String newPath = withDefaultExtension(file, false);
                if (newPath == null || !computer.createDirectory(newPath)) return;
                send(player, computer, activeFile, computer.readFile(activeFile), "FOLDER CREATED");
                return;
            }

            if (action.equals("delete")) {
                if (!computer.deletePath(file)) return;
                send(player, computer, activeFile, computer.readFile(activeFile), "DELETED " + file);
            }
        });
    }

    private static String withDefaultExtension(String requested, boolean file) {
        if (requested == null || requested.isBlank() || requested.length() > 128 ||
                requested.startsWith("/") || requested.contains("\\\\") ||
                requested.contains("..") || requested.contains(":")) return null;
        String path = requested.strip();
        if (file && !path.endsWith(".py") && !path.endsWith(".txt")) path += ".py";
        return path;
    }

    private static String status(RobotEntity robot) {
        return robot == null ? "NO ROBOT CONNECTED" : robot.getRuntimeMessage();
    }

    public static void sendDiagnostic(ServerPlayer player, BlockPos pos, String file,
                                       int line, String message, int revision) {
        if (player == null || player.isRemoved()) return;
        ServerPlayNetworking.send(player, new ComputerDiagnosticPayload(
                pos, file, Math.max(0, line),
                message == null ? "" : message.substring(0, Math.min(message.length(), 240)),
                revision
        ));
    }

    public static void broadcastDiagnostic(ServerLevel level, BlockPos pos, String file,
                                            int line, String message, int revision) {
        if (level == null || pos == null) return;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(Vec3.atCenterOf(pos)) <= 8.0D * 8.0D) {
                sendDiagnostic(player, pos, file, line, message, revision);
            }
        }
    }

    private static void send(ServerPlayer player, ComputerBlockEntity computer, String file,
                             String content, String status) {
        ServerPlayNetworking.send(player, new ComputerOpenPayload(
                computer.getBlockPos(), file, content == null ? "" : content,
                status == null ? "UNKNOWN" : status, computer.getExplorerEntries()));
    }
}
