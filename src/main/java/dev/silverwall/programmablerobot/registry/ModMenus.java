package dev.silverwall.programmablerobot.registry;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.block.entity.StasisPodBlockEntity;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.menu.RobotMenu;
import dev.silverwall.programmablerobot.menu.RobotMenuData;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;

public final class ModMenus {
    public static final ExtendedMenuType<RobotMenu, RobotMenuData> ROBOT_MENU = Registry.register(
            BuiltInRegistries.MENU,
            ProgrammableRobot.id("robot_inventory"),
            new ExtendedMenuType<>(RobotMenu::new, RobotMenuData.STREAM_CODEC)
    );

    private ModMenus() {}
    public static void register() {}

    public static void openRobotMenu(ServerPlayer player, RobotEntity robot) {
        if (robot == null || !robot.isAlive() || robot.level() != player.level()
                || player.distanceToSqr(robot) > 64.0D) return;
        open(player, robot, false, BlockPos.ZERO);
    }

    public static void openRemoteRobotMenu(ServerPlayer player, RobotEntity robot, BlockPos podPos) {
        if (robot == null || !robot.isAlive() || robot.level() != player.level() ||
                !robot.isRemoteControlledBy(player.getUUID()) ||
                !(player.level().getBlockEntity(podPos) instanceof StasisPodBlockEntity pod) ||
                !pod.isRemoteSession(player.getUUID(), robot.getUUID())) return;
        open(player, robot, true, podPos);
    }

    private static void open(ServerPlayer player, RobotEntity robot, boolean remote, BlockPos podPos) {
        if (player.containerMenu instanceof RobotMenu current
                && current.getRobotEntityId() == robot.getId()
                && current.isRemoteControl() == remote) return;
        if (!robot.tryAcquireRobotMenu(player.getUUID())) return;

        ExtendedMenuProvider<RobotMenuData> provider = new ExtendedMenuProvider<RobotMenuData>() {
            @Override
            public RobotMenuData getScreenOpeningData(ServerPlayer openingPlayer) {
                return new RobotMenuData(robot.getId(), remote, podPos);
            }

            @Override
            public Component getDisplayName() {
                return Component.literal(remote ? "ROBOT LINK · " + robot.getRobotName() : robot.getRobotName());
            }

            @Override
            public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player openingPlayer) {
                return new RobotMenu(containerId, inventory, robot, remote, podPos);
            }
        };
        if (player.openMenu(provider).isEmpty()) robot.releaseRobotMenu(player.getUUID());
    }
}
