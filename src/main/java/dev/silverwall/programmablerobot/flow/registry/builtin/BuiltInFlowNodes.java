package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeRegistry;

/** Built-in nodes. Add one definition class and one registration line for each node type. */
public final class BuiltInFlowNodes {
    private BuiltInFlowNodes() { }

    public static void registerAll(FlowNodeRegistry registry) {
        registry.register(new StartNode());
        registry.register(new MoveNode());
        registry.register(new WaitNode());
        registry.register(new BreakNode());
        registry.register(new LookNode());
        registry.register(new UseNode());
        registry.register(new SayNode());
        registry.register(new SubworkflowNode());
        registry.register(new IfNode());
        registry.register(new IfMergeNode());
        registry.register(new ForNode());
        registry.register(new WhileNode());
        registry.register(new LoopEndNode());
        registry.register(new TryNode());
        registry.register(new TryMergeNode());
        registry.register(new SetVariableNode());
        registry.register(new WalkForceNode());
        registry.register(new UpNode());
        registry.register(new DownNode());
        registry.register(new JumpNode());
        registry.register(new JetpackNode());
        registry.register(new MoveToNode());
        registry.register(new HitNode());
        registry.register(new PlaceBlockNode());
        registry.register(new FixPositionNode());
        registry.register(new HarvestNode());
        registry.register(new PlantNode());
        registry.register(new HomeNode());
        registry.register(new EquipNode());
        registry.register(new DropNode());
        registry.register(new UseItemNode());
        registry.register(new TransferNode());
        registry.register(new CraftNode());
        registry.register(new RetryActionNode());
        registry.register(new RecoverNode());
        registry.register(new GpsMarkNode());
        registry.register(new GpsGetNode());
        registry.register(new RouteBeginNode());
        registry.register(new RouteAddNode());
        registry.register(new RouteFollowNode());
        registry.register(new RouteClearNode());
        registry.register(new WanderNode());
        registry.register(new StopWanderNode());
        registry.register(new SitNode());
        registry.register(new DanceNode());
        registry.register(new LookingNode());
        registry.register(new DetectNode());
        registry.register(new InspectNode());
        registry.register(new CanMoveNode());
        registry.register(new ScanEntitiesNode());
        registry.register(new ScanBlocksNode());
        registry.register(new BatteryNode());
        registry.register(new IsChargingNode());
        registry.register(new CoordsNode());
        registry.register(new InventoryNode());
        registry.register(new CountItemNode());
        registry.register(new HasItemNode());
        registry.register(new HasItemsNode());
        registry.register(new SurroundNode());
        registry.register(new RenameNode());
        registry.register(new LogNode());
        registry.register(new WgetNode());
        registry.register(new PastebinNode());
    }
}
