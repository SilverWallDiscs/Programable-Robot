package dev.silverwall.programmablerobot.registry;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.menu.RobotMenu;
import dev.silverwall.programmablerobot.menu.RobotMenuData;
import dev.silverwall.programmablerobot.remote.StasisPodSessions;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** Registry and server-side opener for the robot inventory screen. */
public final class ModMenus {
    public static final ExtendedMenuType<RobotMenu, RobotMenuData> ROBOT_MENU = Registry.register(
            BuiltInRegistries.MENU,
            ProgrammableRobot.id("robot_inventory"),
            new ExtendedMenuType<>(RobotMenu::new, RobotMenuData.STREAM_CODEC)
    );

    private ModMenus() {}

    public static void register() {}

    /** Opens the robot-only storage while this player is linked through a Stasis Pod. */
    public static void openRemoteRobotMenu(ServerPlayer player, RobotEntity robot) {
        if (robot == null || !robot.isAlive() || robot.level() != player.level()
                || !StasisPodSessions.isRemoteRobot(player, robot)) return;
        if (player.containerMenu instanceof RobotMenu current && current.isRemoteMode()
                && current.getRobotEntityId() == robot.getId()) return;
        if (!robot.tryAcquireRobotMenu(player.getUUID())) return;

        ExtendedMenuProvider<RobotMenuData> provider = new ExtendedMenuProvider<RobotMenuData>() {
            @Override
            public RobotMenuData getScreenOpeningData(ServerPlayer openingPlayer) {
                return new RobotMenuData(robot.getId(), true);
            }

            @Override
            public Component getDisplayName() {
                return Component.literal(robot.getRobotName() + " // REMOTE");
            }

            @Override
            public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player openingPlayer) {
                return new RobotMenu(containerId, inventory, robot, true);
            }
        };
        if (player.openMenu(provider).isEmpty()) robot.releaseRobotMenu(player.getUUID());
    }

    public static void openRobotMenu(ServerPlayer player, RobotEntity robot) {
        if (robot == null || !robot.isAlive() || robot.level() != player.level()
                || player.distanceToSqr(robot) > 64.0D) return;
        if (player.containerMenu instanceof RobotMenu current
                && current.getRobotEntityId() == robot.getId()) return;
        if (!robot.tryAcquireRobotMenu(player.getUUID())) return;

        ExtendedMenuProvider<RobotMenuData> provider = new ExtendedMenuProvider<RobotMenuData>() {
            @Override
            public RobotMenuData getScreenOpeningData(ServerPlayer openingPlayer) {
                return new RobotMenuData(robot.getId());
            }

            @Override
            public Component getDisplayName() {
                return Component.literal(robot.getRobotName());
            }

            @Override
            public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player openingPlayer) {
                return new RobotMenu(containerId, inventory, robot);
            }
        };
        if (player.openMenu(provider).isEmpty()) {
            robot.releaseRobotMenu(player.getUUID());
        }
    }
}
