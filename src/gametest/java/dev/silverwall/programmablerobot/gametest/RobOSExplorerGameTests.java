package dev.silverwall.programmablerobot.gametest;

import dev.silverwall.programmablerobot.block.ComputerBlockEntity;
import dev.silverwall.programmablerobot.block.ComputerDesktopFileSystem;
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
import dev.silverwall.programmablerobot.network.ComputerTaskManagerPayload;
import dev.silverwall.programmablerobot.python.RobotPythonRuntime;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import io.netty.buffer.Unpooled;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.UUID;
import java.util.Set;
import dev.silverwall.programmablerobot.automation.RobotFleetAssignmentService;
import dev.silverwall.programmablerobot.automation.RobotFleetBatchAssignmentService;
import dev.silverwall.programmablerobot.automation.RobotFleetMinecraftTargetAdapter;
import dev.silverwall.programmablerobot.flow.model.Connection;
import dev.silverwall.programmablerobot.flow.model.Node;
import dev.silverwall.programmablerobot.flow.model.Workflow;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeRegistry;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeType;
import dev.silverwall.programmablerobot.flow.serialization.FlowSerializer;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import dev.silverwall.programmablerobot.network.ComputerTaskManagerSnapshot;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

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

        // Exercise the exact clientbound codec used by ServerPlayNetworking, not
        // just the in-memory payload factory. Both viewer snapshots must survive
        // the wire representation without changing the permission-filtered entries.
        assertComputerOpenPayloadRoundTrip(level, ownerPayload, "owner");
        assertComputerOpenPayloadRoundTrip(level, strangerPayload, "stranger");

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


    @GameTest(maxTicks = 80)
    public void fleetMinecraftAdapterUsesLiveWorkspaceAndRevalidatesTargets(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos computerPos = helper.absolutePos(new BlockPos(1, 1, 1));
        ComputerBlockEntity computer = placeComputer(level, computerPos);
        UUID owner = UUID.randomUUID();
        RobotEntity robot = spawnRobot(level, computerPos, 2.5D, 0.0D, 2.5D,
                owner, false, "FleetAdapterTarget");

        String previousWorkflow = "ROBOS_FLOW|2\\n";
        String submittedWorkflow = simpleFleetWorkflow();
        if (!robot.saveProgramFile("main.rflow", previousWorkflow)) {
            throw new AssertionError("Could not prepare the previous Fleet workflow.");
        }

        UUID requestId = UUID.randomUUID();
        UUID taskId = RobotFleetCoordinator.taskId(requestId, robot.getUUID());
        RobotFleetProfile.Role role = new RobotFleetProfile.Role("General", 0, List.of(), false);
        AtomicInteger runtimeAttempts = new AtomicInteger();

        RobotFleetMinecraftTargetAdapter.RuntimeStarter runtimeStarter =
                (target, source, sourceMap, flowFile, breakpoints, ownerId, fleetTaskId) -> {
                    if (source == null || source.isBlank() || !sourceMap.containsValue("log")
                            || !"main.rflow".equals(flowFile) || !owner.equals(ownerId)
                            || !taskId.equals(fleetTaskId)) {
                        throw new AssertionError("Prepared Fleet runtime lost its source or task identity.");
                    }
                    return runtimeAttempts.incrementAndGet() > 1;
                };

        RobotFleetAssignmentService.ProfileStore profileStore =
                new RobotFleetAssignmentService.ProfileStore() {
                    @Override public String read() { return computer.getFleetProfileJson(); }
                    @Override public boolean persist(String profileJson) {
                        return computer.setFleetProfileJson(profileJson);
                    }
                };
        RobotFleetAssignmentService.LeaseAccess leaseAccess =
                new RobotFleetAssignmentService.LeaseAccess() {
                    @Override public RobotFleetLeaseRegistry.Claim claim() {
                        return RobotFleetCoordinator.claim(level, robot, owner, requestId);
                    }
                    @Override public void release() {
                        RobotFleetCoordinator.release(level, robot, owner, requestId);
                    }
                };

        RobotFleetMinecraftTargetAdapter targetAdapter = new RobotFleetMinecraftTargetAdapter(
                level, computer, computerPos, robot, owner, "Test Group",
                "main.rflow", submittedWorkflow, runtimeStarter);

        RobotFleetAssignmentService.Result rejected = RobotFleetAssignmentService.assign(
                robot.getUUID(), owner, requestId, taskId, role,
                profileStore, leaseAccess, targetAdapter);
        if (rejected.status() != RobotFleetAssignmentService.Status.FAILED
                || !previousWorkflow.equals(robot.getProgramFile("main.rflow"))
                || RobotFleetProfile.wasTaskDelivered(computer.getFleetProfileJson(), requestId, robot.getUUID())) {
            throw new AssertionError("Live adapter rejection did not restore the previous workflow and marker.");
        }

        RobotFleetAssignmentService.Result accepted = RobotFleetAssignmentService.assign(
                robot.getUUID(), owner, requestId, taskId, role,
                profileStore, leaseAccess, targetAdapter);
        if (accepted.status() != RobotFleetAssignmentService.Status.STARTED
                || runtimeAttempts.get() != 2
                || !RobotFleetProfile.wasTaskDelivered(computer.getFleetProfileJson(), requestId, robot.getUUID())
                || previousWorkflow.equals(robot.getProgramFile("main.rflow"))) {
            throw new AssertionError("Live adapter retry was not accepted and persisted.");
        }

        RobotFleetAssignmentService.Result duplicate = RobotFleetAssignmentService.assign(
                robot.getUUID(), owner, requestId, taskId, role,
                profileStore, leaseAccess, targetAdapter);
        if (duplicate.status() != RobotFleetAssignmentService.Status.DUPLICATE
                || runtimeAttempts.get() != 2) {
            throw new AssertionError("Duplicate Fleet delivery touched the live runtime.");
        }

        UUID competingRequest = UUID.randomUUID();
        if (RobotFleetCoordinator.claim(level, robot, owner, competingRequest)
                != RobotFleetLeaseRegistry.Claim.BUSY) {
            throw new AssertionError("The accepted Fleet task did not retain its exact coordination lease.");
        }
        RobotFleetCoordinator.release(level, robot, owner, requestId);

        UUID stranger = UUID.randomUUID();
        RobotEntity lockedRobot = spawnRobot(level, computerPos, 1.5D, 0.0D, 2.5D,
                stranger, true, "FleetUnauthorizedTarget");
        UUID lockedRequest = UUID.randomUUID();
        RobotFleetMinecraftTargetAdapter lockedAdapter = new RobotFleetMinecraftTargetAdapter(
                level, computer, computerPos, lockedRobot, owner, "Test Group",
                "main.rflow", submittedWorkflow, runtimeStarter);
        RobotFleetAssignmentService.LeaseAccess lockedLease =
                new RobotFleetAssignmentService.LeaseAccess() {
                    @Override public RobotFleetLeaseRegistry.Claim claim() {
                        return RobotFleetCoordinator.claim(level, lockedRobot, owner, lockedRequest);
                    }
                    @Override public void release() {
                        RobotFleetCoordinator.release(level, lockedRobot, owner, lockedRequest);
                    }
                };
        int attemptsBeforeLocked = runtimeAttempts.get();
        RobotFleetAssignmentService.Result locked = RobotFleetAssignmentService.assign(
                lockedRobot.getUUID(), owner, lockedRequest,
                RobotFleetCoordinator.taskId(lockedRequest, lockedRobot.getUUID()),
                role, profileStore, lockedLease, lockedAdapter);
        if (locked.status() != RobotFleetAssignmentService.Status.SKIPPED
                || runtimeAttempts.get() != attemptsBeforeLocked) {
            throw new AssertionError("Live adapter admitted a Security Lock robot owned by another player.");
        }

        RobotEntity removedRobot = spawnRobot(level, computerPos, 0.5D, 0.0D, 2.5D,
                owner, false, "FleetOfflineTarget");
        removedRobot.discard();
        UUID offlineRequest = UUID.randomUUID();
        RobotFleetMinecraftTargetAdapter offlineAdapter = new RobotFleetMinecraftTargetAdapter(
                level, computer, computerPos, removedRobot, owner, "Test Group",
                "main.rflow", submittedWorkflow, runtimeStarter);
        RobotFleetAssignmentService.LeaseAccess offlineLease =
                new RobotFleetAssignmentService.LeaseAccess() {
                    @Override public RobotFleetLeaseRegistry.Claim claim() {
                        return RobotFleetCoordinator.claim(level, removedRobot, owner, offlineRequest);
                    }
                    @Override public void release() {
                        RobotFleetCoordinator.release(level, removedRobot, owner, offlineRequest);
                    }
                };
        int attemptsBeforeOffline = runtimeAttempts.get();
        RobotFleetAssignmentService.Result offline = RobotFleetAssignmentService.assign(
                removedRobot.getUUID(), owner, offlineRequest,
                RobotFleetCoordinator.taskId(offlineRequest, removedRobot.getUUID()),
                role, profileStore, offlineLease, offlineAdapter);
        if (offline.status() != RobotFleetAssignmentService.Status.SKIPPED
                || runtimeAttempts.get() != attemptsBeforeOffline) {
            throw new AssertionError("Live adapter admitted an unloaded robot.");
        }

        helper.succeed();
    }


    @GameTest(maxTicks = 120)
    public void fleetBatchAssignmentIntegratesSavedProfileLiveAdaptersAndRecovery(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos computerPos = helper.absolutePos(new BlockPos(1, 1, 1));
        ComputerBlockEntity computer = placeComputer(level, computerPos);
        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();

        RobotEntity rejectedRobot = spawnRobot(level, computerPos, 2.5D, 0.0D, 2.5D,
                owner, false, "FleetBatchRejected");
        RobotEntity lockedRobot = spawnRobot(level, computerPos, 1.5D, 0.0D, 2.5D,
                stranger, true, "FleetBatchLocked");
        RobotEntity offlineRobot = spawnRobot(level, computerPos, 0.5D, 0.0D, 2.5D,
                owner, false, "FleetBatchOffline");
        RobotEntity acceptedRobot = spawnRobot(level, computerPos, 2.5D, 0.0D, 1.5D,
                owner, false, "FleetBatchAccepted");
        offlineRobot.discard();

        String rejectedPrevious = "print('rejected robot original')\n";
        String acceptedPrevious = "print('accepted robot original')\n";
        if (!rejectedRobot.saveProgramFile("main.rflow", rejectedPrevious)
                || !acceptedRobot.saveProgramFile("main.rflow", acceptedPrevious)) {
            throw new AssertionError("Could not prepare the Fleet batch workspace fixtures.");
        }

        String profile = RobotFleetProfile.saveGroup(computer.getFleetProfileJson(), "Batch",
                List.of(rejectedRobot.getUUID(), lockedRobot.getUUID(),
                        offlineRobot.getUUID(), acceptedRobot.getUUID()));
        profile = RobotFleetProfile.saveRole(profile, "General", 0, List.of(), false);
        if (!computer.setFleetProfileJson(profile)) {
            throw new AssertionError("Could not persist Fleet batch groups and roles.");
        }

        RobotFleetProfile.Profile savedProfile = RobotFleetProfile.parse(computer.getFleetProfileJson());
        RobotFleetProfile.Group group = RobotFleetProfile.findGroup(savedProfile, "Batch");
        RobotFleetProfile.Role role = RobotFleetProfile.findRole(savedProfile, "General");
        if (group == null || role == null || group.robotIds().size() != 4) {
            throw new AssertionError("Persisted Fleet group or role could not be loaded for assignment.");
        }

        UUID requestId = UUID.randomUUID();
        String submittedWorkflow = simpleFleetWorkflow();
        Map<UUID, RobotEntity> targets = Map.of(
                rejectedRobot.getUUID(), rejectedRobot,
                lockedRobot.getUUID(), lockedRobot,
                offlineRobot.getUUID(), offlineRobot,
                acceptedRobot.getUUID(), acceptedRobot);

        RobotFleetBatchAssignmentService.Summary<RobotEntity> batch;
        try {
            batch = RobotFleetBatchAssignmentService.execute(
                    group.robotIds(),
                    targetId -> RobotFleetProfile.wasTaskDelivered(
                            computer.getFleetProfileJson(), requestId, targetId),
                    targetId -> {
                        RobotEntity target = targets.get(targetId);
                        if (target == null || !target.isAlive() || target.isRemoved()
                                || target.level() != level || !target.canBeAccessedBy(owner)) {
                            return null;
                        }
                        return target;
                    },
                    (targetId, target) -> {
                        UUID taskId = RobotFleetCoordinator.taskId(requestId, targetId);
                        RobotFleetAssignmentService.ProfileStore profileStore =
                                new RobotFleetAssignmentService.ProfileStore() {
                                    @Override public String read() { return computer.getFleetProfileJson(); }
                                    @Override public boolean persist(String value) {
                                        return computer.setFleetProfileJson(value);
                                    }
                                };
                        RobotFleetAssignmentService.LeaseAccess lease =
                                new RobotFleetAssignmentService.LeaseAccess() {
                                    @Override public RobotFleetLeaseRegistry.Claim claim() {
                                        return RobotFleetCoordinator.claim(level, target, owner, requestId);
                                    }
                                    @Override public void release() {
                                        RobotFleetCoordinator.release(level, target, owner, requestId);
                                    }
                                };
                        RobotFleetMinecraftTargetAdapter adapter = new RobotFleetMinecraftTargetAdapter(
                                level, computer, computerPos, target, owner, "Batch",
                                "main.rflow", submittedWorkflow,
                                (runtimeRobot, source, sourceMap, flowFile, breakpoints, ownerId, fleetTaskId) -> {
                                    if (source == null || source.isBlank() || sourceMap.isEmpty()
                                            || !"main.rflow".equals(flowFile) || !owner.equals(ownerId)
                                            || !taskId.equals(fleetTaskId)) {
                                        throw new AssertionError("Fleet batch lost its compiled workflow or lease identity.");
                                    }
                                    if (runtimeRobot == rejectedRobot) return false;
                                    return RobotPythonRuntime.tryStart(runtimeRobot,
                                            "import time\ntime.sleep(30)\n" + source,
                                            sourceMap, flowFile, breakpoints, ownerId, fleetTaskId);
                                });
                        return RobotFleetAssignmentService.assign(
                                targetId, owner, requestId, taskId, role, profileStore, lease, adapter);
                    });
            if (batch.started() != 1 || batch.skipped() != 2 || batch.duplicates() != 0 || batch.failed() != 1
                    || batch.outcomes().size() != 4) {
                throw new AssertionError("Fleet batch summary did not isolate rejected, locked and offline targets: "
                        + batch);
            }
            if (batch.outcomes().get(0).status() != RobotFleetBatchAssignmentService.Status.FAILED
                    || batch.outcomes().get(1).status() != RobotFleetBatchAssignmentService.Status.SKIPPED
                    || batch.outcomes().get(2).status() != RobotFleetBatchAssignmentService.Status.SKIPPED
                    || batch.outcomes().get(3).status() != RobotFleetBatchAssignmentService.Status.STARTED) {
                throw new AssertionError("Fleet batch outcomes changed target order or status.");
            }
            if (!rejectedPrevious.equals(rejectedRobot.getProgramFile("main.rflow"))
                    || RobotFleetProfile.wasTaskDelivered(
                            computer.getFleetProfileJson(), requestId, rejectedRobot.getUUID())) {
                throw new AssertionError("Rejected target did not restore its workflow and delivery marker.");
            }
            if (!RobotFleetProfile.wasTaskDelivered(
                    computer.getFleetProfileJson(), requestId, acceptedRobot.getUUID())
                    || acceptedPrevious.equals(acceptedRobot.getProgramFile("main.rflow"))) {
                throw new AssertionError("Accepted target did not persist its workflow and delivery marker.");
            }
            if (RobotFleetProfile.wasTaskDelivered(computer.getFleetProfileJson(), requestId, lockedRobot.getUUID())
                    || RobotFleetProfile.wasTaskDelivered(computer.getFleetProfileJson(), requestId, offlineRobot.getUUID())) {
                throw new AssertionError("Skipped targets must not receive a delivery marker.");
            }

            UUID rejectedRetry = UUID.randomUUID();
            if (RobotFleetCoordinator.claim(level, rejectedRobot, owner, rejectedRetry)
                    != RobotFleetLeaseRegistry.Claim.ACQUIRED) {
                throw new AssertionError("Rejected target retained its Fleet lease.");
            }
            RobotFleetCoordinator.release(level, rejectedRobot, owner, rejectedRetry);

            UUID acceptedTaskId = RobotFleetCoordinator.taskId(requestId, acceptedRobot.getUUID());
            if (!RobotPythonRuntime.isFleetTaskActive(acceptedRobot, owner, acceptedTaskId)) {
                throw new AssertionError("Accepted batch target is not running under its exact Fleet task identity.");
            }
            if (RobotFleetCoordinator.claim(level, acceptedRobot, stranger, UUID.randomUUID())
                    != RobotFleetLeaseRegistry.Claim.BUSY) {
                throw new AssertionError("Accepted batch target did not retain its coordination lease.");
            }

            JsonObject snapshot = JsonParser.parseString(
                    ComputerTaskManagerSnapshot.build(owner, level, computer)).getAsJsonObject();
            if (snapshot.getAsJsonArray("groups").size() != 1
                    || snapshot.getAsJsonArray("roles").size() != 1) {
                throw new AssertionError("Task Manager did not expose the persisted Fleet group and role.");
            }
            JsonObject activeEntry = findTaskRobot(snapshot.getAsJsonArray("robots"), acceptedRobot.getUUID());
            if (activeEntry == null || !Set.of("QUEUED", "STARTING", "RUNNING")
                    .contains(activeEntry.get("state").getAsString())) {
                throw new AssertionError("Task Manager did not expose the accepted Fleet runtime state.");
            }
        } finally {
            RobotPythonRuntime.stop(acceptedRobot);
            RobotFleetCoordinator.release(level, acceptedRobot, owner, requestId);
        }

        JsonObject stoppedSnapshot = JsonParser.parseString(
                ComputerTaskManagerSnapshot.build(owner, level, computer)).getAsJsonObject();
        JsonObject stoppedEntry = findTaskRobot(
                stoppedSnapshot.getAsJsonArray("robots"), acceptedRobot.getUUID());
        if (stoppedEntry == null || !"STOPPED".equals(stoppedEntry.get("state").getAsString())) {
            throw new AssertionError("Task Manager did not reflect Fleet runtime termination.");
        }
        helper.succeed();
    }

    @GameTest(maxTicks = 40)
    public void computerDesktopFilesystemIsIsolatedFromRobotWorkspaces(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos computerPos = helper.absolutePos(new BlockPos(1, 1, 1));
        ComputerBlockEntity computer = placeComputer(level, computerPos);
        UUID owner = UUID.randomUUID();
        RobotEntity robot = spawnRobot(level, computerPos, 2.5D, 0.0D, 2.5D,
                owner, false, "DesktopIsolationRobot");

        ComputerDesktopFileSystem desktop = computer.getDesktopFileSystem();
        if (!desktop.createDirectory("desktop/projects")
                || !desktop.createDirectory("desktop/projects/notes")
                || !desktop.createFile("desktop/projects/notes/readme.txt")
                || !desktop.saveFile("desktop/projects/notes/readme.txt", "Computer-owned notes")) {
            throw new AssertionError("Computer desktop filesystem rejected a valid create/save sequence.");
        }

        String snapshot = computer.getExplorerEntries(level, owner);
        if (!snapshot.contains("D|desktop" + (char) 10)
                || !snapshot.contains("D|desktop/projects" + (char) 10)
                || !snapshot.contains("F|desktop/projects/notes/readme.txt" + (char) 10)) {
            throw new AssertionError("Computer desktop files were not included in the authorized explorer snapshot.");
        }
        if (!"Computer-owned notes".equals(desktop.readFile("desktop/projects/notes/readme.txt"))) {
            throw new AssertionError("Computer desktop filesystem did not retain the saved file contents.");
        }
        if (robot.getProgramFile("projects/notes/readme.txt") != null
                || robot.getProgramFile("desktop/projects/notes/readme.txt") != null) {
            throw new AssertionError("Computer desktop files leaked into the robot-owned workspace.");
        }
        if (desktop.createFile("../robot/main.py")
                || desktop.saveFile("desktop/projects/notes/readme.txt", "x".repeat(
                        ComputerDesktopFileSystem.MAX_FILE_CHARACTERS + 1))) {
            throw new AssertionError("Computer desktop filesystem accepted an unsafe path or oversized file.");
        }

        helper.succeed();
    }

    @GameTest(maxTicks = 80)
    public void taskManagerSnapshotReportsSavedFleetAndViewerAuthorizedLiveStatus(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos computerPos = helper.absolutePos(new BlockPos(1, 1, 1));
        ComputerBlockEntity computer = placeComputer(level, computerPos);

        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        RobotEntity ownedRobot = spawnRobot(level, computerPos, 2.5D, 0.0D, 2.5D,
                owner, false, "TaskManagerOwned");
        RobotEntity ownedLockedRobot = spawnRobot(level, computerPos, 1.5D, 0.0D, 2.5D,
                owner, true, "TaskManagerOwnedLocked");
        RobotEntity foreignLockedRobot = spawnRobot(level, computerPos, 0.5D, 0.0D, 2.5D,
                stranger, true, "TaskManagerForeignLocked");

        String profile = RobotFleetProfile.saveGroup(
                computer.getFleetProfileJson(), "Mining",
                List.of(ownedRobot.getUUID(), ownedLockedRobot.getUUID()));
        profile = RobotFleetProfile.saveRole(profile, "Miner", 55,
                List.of("scanner", "long_arm"), true);
        if (!computer.setFleetProfileJson(profile)) {
            throw new AssertionError("Could not persist the Task Manager Fleet fixture.");
        }

        UUID requestId = UUID.randomUUID();
        UUID taskId = RobotFleetCoordinator.taskId(requestId, ownedRobot.getUUID());
        if (!RobotPythonRuntime.tryStart(ownedRobot,
                "import time\\ntime.sleep(30)\\n", null, "main.rflow", Set.of(), owner, taskId)) {
            throw new AssertionError("Task Manager fixture runtime was not admitted.");
        }

        try {
            String ownerSnapshot = ComputerTaskManagerSnapshot.build(owner, level, computer);
            if (ownerSnapshot == null || ownerSnapshot.length() > ComputerTaskManagerPayload.MAX_SNAPSHOT_CHARS) {
                throw new AssertionError("Owner Task Manager snapshot was missing or exceeded its payload budget.");
            }
            JsonObject ownerJson = JsonParser.parseString(ownerSnapshot).getAsJsonObject();

            JsonArray groups = ownerJson.getAsJsonArray("groups");
            JsonArray roles = ownerJson.getAsJsonArray("roles");
            JsonArray robots = ownerJson.getAsJsonArray("robots");
            if (groups.size() != 1 || !"Mining".equals(groups.get(0).getAsJsonObject().get("name").getAsString())
                    || groups.get(0).getAsJsonObject().getAsJsonArray("robots").size() != 2) {
                throw new AssertionError("Task Manager snapshot did not preserve saved Fleet group membership.");
            }
            if (roles.size() != 1 || !"Miner".equals(roles.get(0).getAsJsonObject().get("name").getAsString())
                    || roles.get(0).getAsJsonObject().get("minimumBattery").getAsInt() != 55
                    || roles.get(0).getAsJsonObject().getAsJsonArray("requiredUpgrades").size() != 2) {
                throw new AssertionError("Task Manager snapshot did not expose the saved Fleet role configuration.");
            }

            JsonObject ownedEntry = findTaskRobot(robots, ownedRobot.getUUID());
            if (ownedEntry == null) throw new AssertionError("Owner's accessible robot was absent from Task Manager.");
            String processState = ownedEntry.get("state").getAsString();
            if (!Set.of("QUEUED", "STARTING", "RUNNING").contains(processState)) {
                throw new AssertionError("Task Manager did not report the live runtime state: " + processState);
            }
            if (findTaskRobot(robots, ownedLockedRobot.getUUID()) == null) {
                throw new AssertionError("Owner could not see their own Security Lock robot in Task Manager.");
            }
            if (findTaskRobot(robots, foreignLockedRobot.getUUID()) != null) {
                throw new AssertionError("Task Manager leaked a foreign Security Lock robot to the viewer.");
            }

            String strangerSnapshot = ComputerTaskManagerSnapshot.build(stranger, level, computer);
            JsonArray strangerRobots = JsonParser.parseString(strangerSnapshot)
                    .getAsJsonObject().getAsJsonArray("robots");
            if (findTaskRobot(strangerRobots, foreignLockedRobot.getUUID()) == null
                    || findTaskRobot(strangerRobots, ownedLockedRobot.getUUID()) != null) {
                throw new AssertionError("Task Manager did not re-evaluate Security Lock visibility for another viewer.");
            }
        } finally {
            RobotPythonRuntime.stop(ownedRobot);
            RobotFleetCoordinator.release(level, ownedRobot, owner, requestId);
        }

        String stoppedSnapshot = ComputerTaskManagerSnapshot.build(owner, level, computer);
        JsonObject stoppedEntry = findTaskRobot(
                JsonParser.parseString(stoppedSnapshot).getAsJsonObject().getAsJsonArray("robots"),
                ownedRobot.getUUID());
        if (stoppedEntry == null || !"STOPPED".equals(stoppedEntry.get("state").getAsString())) {
            throw new AssertionError("Task Manager did not reflect the stopped runtime state.");
        }
        helper.succeed();
    }

    private static void assertComputerOpenPayloadRoundTrip(ServerLevel level,
                                                             ComputerOpenPayload expected,
                                                             String viewerLabel) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(
                Unpooled.buffer(), level.registryAccess());
        try {
            ComputerOpenPayload.CODEC.encode(buffer, expected);
            ComputerOpenPayload decoded = ComputerOpenPayload.CODEC.decode(buffer);
            if (!expected.pos().equals(decoded.pos())
                    || !expected.file().equals(decoded.file())
                    || !expected.content().equals(decoded.content())
                    || !expected.status().equals(decoded.status())
                    || !expected.entries().equals(decoded.entries())) {
                throw new AssertionError("computer_open payload changed during clientbound codec round-trip for "
                        + viewerLabel + ".");
            }
        } finally {
            buffer.release();
        }
    }

    private static JsonObject findTaskRobot(JsonArray robots, UUID robotId) {
        String root = "@" + robotId;
        for (var element : robots) {
            if (!element.isJsonObject()) continue;
            JsonObject entry = element.getAsJsonObject();
            if (root.equals(entry.has("root") ? entry.get("root").getAsString() : "")) return entry;
        }
        return null;
    }

    private static String simpleFleetWorkflow() {
        Workflow workflow = new Workflow("fleet-live", "Fleet live adapter test");
        addFleetNode(workflow, "start", "START", Map.of());
        Map<String, String> logValues = new LinkedHashMap<>();
        FlowNodeType logType = FlowNodeRegistry.builtIns().require("LOG");
        logType.parameters().forEach(parameter -> logValues.put(parameter.id(), parameter.defaultValue()));
        logValues.put("message", "Fleet adapter GameTest");
        workflow.addNode(new Node("log", "LOG", 220, 0, logType.ports(), logValues));
        workflow.addConnection(new Connection("start", "next", "log", "in"));
        return FlowSerializer.serializeForStorage(workflow);
    }

    private static void addFleetNode(Workflow workflow, String id, String type, Map<String, String> overrides) {
        FlowNodeType definition = FlowNodeRegistry.builtIns().require(type);
        Map<String, String> values = new LinkedHashMap<>();
        definition.parameters().forEach(parameter -> values.put(parameter.id(), parameter.defaultValue()));
        values.putAll(overrides);
        workflow.addNode(new Node(id, type, 0, 0, definition.ports(), values));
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
