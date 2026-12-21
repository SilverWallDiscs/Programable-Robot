package dev.silverwall.programmablerobot.automation;

import dev.silverwall.programmablerobot.block.ComputerBlockEntity;
import dev.silverwall.programmablerobot.entity.RobotEntity;
import dev.silverwall.programmablerobot.flow.runtime.FlowDebugProfile;
import dev.silverwall.programmablerobot.flow.runtime.FlowExecutionService;
import dev.silverwall.programmablerobot.interaction.RobotDiscoveryPolicy;
import dev.silverwall.programmablerobot.python.RobotExecutionConfig;
import dev.silverwall.programmablerobot.upgrade.RobotUpgrade;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Minecraft-backed target adapter used by the production Fleet assignment path.
 *
 * Keeping the live entity, computer workspace and runtime boundary together lets
 * Fabric GameTests exercise the same eligibility and delivery code as packet requests.
 */
public final class RobotFleetMinecraftTargetAdapter
        implements RobotFleetAssignmentService.TargetAdapter<FlowExecutionService.PreparedFlow> {

    @FunctionalInterface
    public interface RuntimeStarter {
        boolean start(RobotEntity robot, String source,
                      Map<Integer, String> flowSourceMap, String flowFile,
                      Set<String> breakpoints, UUID ownerPlayerId, UUID fleetTaskId);
    }

    private final ServerLevel level;
    private final ComputerBlockEntity computer;
    private final BlockPos computerPos;
    private final RobotEntity robot;
    private final UUID ownerPlayerId;
    private final String groupName;
    private final String sourceWorkflowPath;
    private final String submittedDocument;
    private final RuntimeStarter runtimeStarter;

    public RobotFleetMinecraftTargetAdapter(ServerLevel level,
                                            ComputerBlockEntity computer,
                                            BlockPos computerPos,
                                            RobotEntity robot,
                                            UUID ownerPlayerId,
                                            String groupName,
                                            String sourceWorkflowPath,
                                            String submittedDocument,
                                            RuntimeStarter runtimeStarter) {
        if (level == null || computer == null || computerPos == null || robot == null
                || ownerPlayerId == null || groupName == null || sourceWorkflowPath == null
                || !sourceWorkflowPath.endsWith(".rflow") || submittedDocument == null
                || submittedDocument.isBlank() || runtimeStarter == null) {
            throw new IllegalArgumentException("Minecraft Fleet target adapter is missing required data.");
        }
        this.level = level;
        this.computer = computer;
        this.computerPos = computerPos.immutable();
        this.robot = robot;
        this.ownerPlayerId = ownerPlayerId;
        this.groupName = groupName;
        this.sourceWorkflowPath = sourceWorkflowPath;
        this.submittedDocument = submittedDocument;
        this.runtimeStarter = runtimeStarter;
    }

    @Override
    public RobotFleetAssignmentPolicy.Candidate candidate() {
        boolean loaded = robot.isAlive() && !robot.isRemoved()
                && robot.level() == level && level.hasChunkAt(robot.blockPosition());
        double distanceSquared = robot.position().distanceToSqr(Vec3.atCenterOf(computerPos));
        boolean accessible = RobotDiscoveryPolicy.isVisible(
                loaded, robot.canBeAccessedBy(ownerPlayerId),
                robot.hasUpgrade(RobotUpgrade.ANTENNA), distanceSquared);

        int batteryPercent = RobotFleetAssignmentPolicy.batteryPercentFloor(
                robot.getBatteryLevel(), robot.getBatteryCapacity());
        Set<String> installedUpgrades = new LinkedHashSet<>();
        for (RobotUpgrade upgrade : RobotUpgrade.values()) {
            if (robot.hasUpgrade(upgrade)) installedUpgrades.add(upgrade.id());
        }

        return new RobotFleetAssignmentPolicy.Candidate(
                loaded, accessible, robot.isRunning(), robot.isRemoteControlled(),
                robot.isPerformingAction(), batteryPercent, installedUpgrades);
    }

    @Override
    public FlowExecutionService.PreparedFlow prepare() {
        return FlowExecutionService.prepare(submittedDocument,
                RobotExecutionConfig.flowLimits(),
                RobotExecutionConfig.flowCompilerOptions(),
                robot::getProgramFile);
    }

    @Override
    public String previousWorkflow() {
        // Preserve the original migration order: validate the submitted Flow first,
        // then migrate the previous Python entry point before capturing the old file.
        computer.migrateLegacyProgramTo(robot);
        robot.setLinkedComputerPos(computerPos);
        robot.setLogs("");
        robot.appendLog("[FLEET] Preparing validated workflow " + sourceWorkflowPath
                + " for fleet group '" + groupName + "'.");
        return robot.getProgramFile(sourceWorkflowPath);
    }

    @Override
    public String storedWorkflow(FlowExecutionService.PreparedFlow prepared) {
        return prepared.storedDocument();
    }

    @Override
    public boolean saveWorkflow(String document) {
        return robot.saveProgramFile(sourceWorkflowPath, document);
    }

    @Override
    public boolean restoreWorkflow(String previousDocument) {
        return previousDocument == null
                ? robot.deleteProgramPath(sourceWorkflowPath)
                : robot.saveProgramFile(sourceWorkflowPath, previousDocument);
    }

    @Override
    public boolean start(FlowExecutionService.PreparedFlow prepared, UUID fleetTaskId) {
        Set<String> breakpoints = FlowDebugProfile.breakpointsFor(
                robot.getProgramFile(FlowDebugProfile.FILE_PATH), sourceWorkflowPath);
        return runtimeStarter.start(robot, prepared.compilation().source(),
                prepared.compilation().lineToNodeId(), sourceWorkflowPath, breakpoints,
                ownerPlayerId, fleetTaskId);
    }
}
