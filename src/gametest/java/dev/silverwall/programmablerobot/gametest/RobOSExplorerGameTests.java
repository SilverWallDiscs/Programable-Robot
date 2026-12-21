package dev.silverwall.programmablerobot.gametest;

import dev.silverwall.programmablerobot.block.ComputerBlockEntity;
import dev.silverwall.programmablerobot.automation.RobotFleetDeliveryTransaction;
import dev.silverwall.programmablerobot.automation.RobotFleetCoordinator;
import dev.silverwall.programmablerobot.automation.RobotFleetLeaseRegistry;
import dev.silverwall.programmablerobot.automation.RobotFleetProfile;
import dev.silverwall.programmablerobot.block.ComputerBlock;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.registry.ModBlocks;
import dev.silverwall.programmablerobot.registry.ModEntities;
import dev.silverwall.programmablerobot.registry.ModItems;
import dev.silverwall.programmablerobot.network.ComputerOpenPayload;
import dev.silverwall.programmablerobot.python.RobotPythonRuntime;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.UUID;
import java.util.Set;

/** Live server-world regressions for RobOS explorer discovery and Security Lock filtering. */
public final class RobOSExplorerGameTests {
    @GameTest(maxTicks = 40)
    public void explorerSnapshotFiltersOwnedSecurityLockedRobots(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos computerPos = helper.absolutePos(new BlockPos(1, 1, 1));
        ComputerBlockEntity computer = placeComputer(level, computerPos);

        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        RobotEntity ownedLocked = spawnRobot(level, computerPos, 1.5D, 0.0D, 0.5D,
                owner, true, "OwnedLocked");
        RobotEntity unclaimedLocked = spawnRobot(level, computerPos, 0.5D, 0.0D, 2.0D,
                null, true, "UnclaimedLocked");
        RobotEntity unlocked = spawnRobot(level, computerPos, 2.5D, 0.0D, 2.0D,
                owner, false, "Unlocked");
        RobotEntity outsideNormalRange = spawnRobot(level, computerPos, 4.5D, 0.0D, 0.5D,
                owner, false, "OutsideNormalRange");
        RobotEntity antennaRobot = spawnRobot(level, computerPos, 5.5D, 0.0D, 0.5D,
                owner, false, "AntennaRobot");
        antennaRobot.setRobotUpgrade(0, new ItemStack(ModItems.UPGRADE_ANTENNA));

        ComputerOpenPayload ownerPayload =
                ComputerOpenPayload.initialSnapshot(computerPos, computer, level, owner, "TEST OWNER");
        ComputerOpenPayload strangerPayload =
                ComputerOpenPayload.initialSnapshot(computerPos, computer, level, stranger, "TEST STRANGER");
        String ownerSnapshot = ownerPayload.entries();
        String strangerSnapshot = strangerPayload.entries();
        if (!ownerPayload.file().equals("help/info.rtf") || !ownerPayload.status().equals("TEST OWNER")
                || !strangerPayload.status().equals("TEST STRANGER")) {
            throw new AssertionError("Initial computer-open payload metadata was not preserved.");
        }

        assertVisible(ownerSnapshot, ownedLocked, "owner should see their Security Lock robot");
        assertVisible(strangerSnapshot, ownedLocked, "stranger must not see an owned Security Lock robot", false);
        assertVisible(ownerSnapshot, unclaimedLocked, "owner should see an unclaimed Security Lock robot");
        assertVisible(strangerSnapshot, unclaimedLocked, "unclaimed Security Lock robot remains accessible");
        assertVisible(ownerSnapshot, unlocked, "owner should see an unlocked robot");
        assertVisible(strangerSnapshot, unlocked, "stranger should see an unlocked robot");
        assertVisible(ownerSnapshot, outsideNormalRange, "normal robots outside three blocks must be hidden", false);
        assertVisible(strangerSnapshot, outsideNormalRange, "normal robots outside three blocks must be hidden", false);
        assertVisible(ownerSnapshot, antennaRobot, "antenna robots should be visible beyond normal range");
        assertVisible(strangerSnapshot, antennaRobot, "unlocked antenna robots remain visible to other players");

        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void fleetDeliveryRollbackRestoresTheRealRobotWorkspace(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos computerPos = helper.absolutePos(new BlockPos(1, 1, 1));
        ComputerBlockEntity computer = placeComputer(level, computerPos);
        RobotEntity robot = spawnRobot(level, computerPos, 2.5D, 0.0D, 2.5D,
                UUID.randomUUID(), false, "FleetRollbackTarget");

        UUID existingRequest = UUID.randomUUID();
        String existingFile = "main.rflow";
        String originalWorkflow = "print('previous workflow')\n";
        String assignedWorkflow = "print('fleet workflow')\n";
        if (!robot.saveProgramFile(existingFile, originalWorkflow)) {
            throw new AssertionError("Could not prepare the existing test workflow.");
        }

        RobotFleetDeliveryTransaction.Result existingFileResult =
                RobotFleetDeliveryTransaction.execute(
                        computer.getFleetProfileJson(), existingRequest, robot.getUUID(),
                        computer::setFleetProfileJson,
                        () -> robot.saveProgramFile(existingFile, assignedWorkflow),
                        () -> robot.saveProgramFile(existingFile, originalWorkflow),
                        () -> false);

        if (existingFileResult.status() != RobotFleetDeliveryTransaction.Status.RUNTIME_REJECTED) {
            throw new AssertionError("Expected runtime rejection for existing workflow, got "
                    + existingFileResult.status() + ".");
        }
        if (!originalWorkflow.equals(robot.getProgramFile(existingFile))) {
            throw new AssertionError("Runtime rejection did not restore the previous robot workflow.");
        }
        if (RobotFleetProfile.wasTaskDelivered(computer.getFleetProfileJson(),
                existingRequest, robot.getUUID())) {
            throw new AssertionError("Rejected runtime left a persisted Fleet delivery marker.");
        }

        UUID newFileRequest = UUID.randomUUID();
        String newFile = "modules/fleet-created.rflow";
        RobotFleetDeliveryTransaction.Result newFileResult =
                RobotFleetDeliveryTransaction.execute(
                        computer.getFleetProfileJson(), newFileRequest, robot.getUUID(),
                        computer::setFleetProfileJson,
                        () -> robot.saveProgramFile(newFile, assignedWorkflow),
                        () -> robot.deleteProgramPath(newFile),
                        () -> false);

        if (newFileResult.status() != RobotFleetDeliveryTransaction.Status.RUNTIME_REJECTED) {
            throw new AssertionError("Expected runtime rejection for new workflow, got "
                    + newFileResult.status() + ".");
        }
        if (robot.getProgramFile(newFile) != null) {
            throw new AssertionError("Rejected runtime left a new workflow file in robot storage.");
        }
        if (RobotFleetProfile.wasTaskDelivered(computer.getFleetProfileJson(),
                newFileRequest, robot.getUUID())) {
            throw new AssertionError("Rejected new workflow left a persisted Fleet delivery marker.");
        }

        helper.succeed();
    }


    @GameTest(maxTicks = 240)
    public void fleetCoordinatorRenewsLiveRuntimeLeaseAndReleasesItOnStop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos computerPos = helper.absolutePos(new BlockPos(1, 1, 1));
        placeComputer(level, computerPos);
        RobotEntity robot = spawnRobot(level, computerPos, 2.5D, 0.0D, 2.5D,
                UUID.randomUUID(), false, "FleetLeaseTarget");

        UUID owner = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();
        UUID taskId = RobotFleetCoordinator.taskId(requestId, robot.getUUID());
        if (RobotFleetCoordinator.claim(level, robot, owner, requestId)
                != RobotFleetLeaseRegistry.Claim.ACQUIRED) {
            throw new AssertionError("The initial Fleet lease was not acquired.");
        }

        boolean admitted = RobotPythonRuntime.tryStart(robot,
                "import time\ntime.sleep(30)\n", null, "main.rflow", Set.of(), owner, taskId);
        if (!admitted) {
            RobotFleetCoordinator.release(level, robot, owner, requestId);
            throw new AssertionError("The live Python runtime rejected the Fleet task.");
        }

        helper.runAtTickTime(205, () -> {
            UUID competingOwner = UUID.randomUUID();
            UUID competingRequest = UUID.randomUUID();
            try {
                RobotFleetLeaseRegistry.Claim competing = RobotFleetCoordinator.claim(
                        level, robot, competingOwner, competingRequest);
                if (competing != RobotFleetLeaseRegistry.Claim.BUSY) {
                    if (competing == RobotFleetLeaseRegistry.Claim.ACQUIRED) {
                        RobotFleetCoordinator.release(level, robot, competingOwner, competingRequest);
                    }
                    throw new AssertionError("The authoritative robot tick did not renew the live Fleet lease.");
                }
            } finally {
                RobotPythonRuntime.stop(robot);
            }

            helper.runAtTickTime(207, () -> {
                try {
                    RobotFleetLeaseRegistry.Claim reclaimed = RobotFleetCoordinator.claim(
                            level, robot, competingOwner, competingRequest);
                    if (reclaimed != RobotFleetLeaseRegistry.Claim.ACQUIRED) {
                        throw new AssertionError("Stopping the Fleet runtime did not release its exact lease.");
                    }
                    RobotFleetCoordinator.release(level, robot, competingOwner, competingRequest);
                } finally {
                    RobotFleetCoordinator.release(level, robot, owner, requestId);
                }
                helper.succeed();
            });
        });
    }

    private static ComputerBlockEntity placeComputer(ServerLevel level, BlockPos computerPos) {
        level.setBlock(computerPos,
                ModBlocks.COMPUTER.defaultBlockState().setValue(ComputerBlock.HALF, DoubleBlockHalf.LOWER),
                3);
        level.setBlock(computerPos.above(),
                ModBlocks.COMPUTER.defaultBlockState().setValue(ComputerBlock.HALF, DoubleBlockHalf.UPPER),
                3);
        if (level.getBlockEntity(computerPos) instanceof ComputerBlockEntity computer) return computer;
        throw new AssertionError("Computer block did not create its ComputerBlockEntity.");
    }

    private static RobotEntity spawnRobot(ServerLevel level, BlockPos computerPos,
                                          double offsetX, double offsetY, double offsetZ,
                                          UUID owner, boolean securityLock, String name) {
        RobotEntity robot = ModEntities.ROBOT.create(level, EntitySpawnReason.SPAWN_ITEM_USE);
        if (robot == null) throw new AssertionError("Robot entity type could not create " + name + ".");
        robot.setPos(computerPos.getX() + offsetX,
                computerPos.getY() + offsetY,
                computerPos.getZ() + offsetZ);
        robot.setRobotName(name);
        robot.setRobotOwner(owner);
        if (securityLock) {
            robot.setRobotUpgrade(0, new ItemStack(ModItems.UPGRADE_SECURITY_LOCK));
        }
        if (!level.addFreshEntity(robot)) throw new AssertionError("Could not add test robot " + name + ".");
        return robot;
    }

    private static void assertVisible(String snapshot, RobotEntity robot,
                                      String message) {
        assertVisible(snapshot, robot, message, true);
    }

    private static void assertVisible(String snapshot, RobotEntity robot,
                                      String message, boolean expected) {
        String metadataPrefix = "D|@" + robot.getUUID() + "|";
        boolean visible = snapshot.contains(metadataPrefix);
        if (visible != expected) {
            throw new AssertionError(message + " (expected visible=" + expected + ", got " + visible + ").");
        }
    }
}
