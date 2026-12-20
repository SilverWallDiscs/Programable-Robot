package dev.silverwall.programmablerobot.flow.registry.builtin;

import dev.silverwall.programmablerobot.flow.registry.FlowNodeCategory;
import dev.silverwall.programmablerobot.flow.registry.FlowParameterDefinition;

import java.util.List;

/** Additional Phase 14 RobotApi nodes kept together to keep registration compact. */
final class CraftNode extends RobotApiFlowNodeDefinition {
    CraftNode() {
        super("CRAFT", FlowNodeCategory.ACTION, "Craft recipe", "hammer",
                "Crafts a registered 3x3 crafting recipe using items in robot storage and hand.",
                "Use the recipe ID (not the output item ID). Up to 16 crafts run per node; inputs and remainders are committed only when the complete result fits.",
                "integer", "craft", null, List.of(
                FlowParameterDefinition.string("recipe", "Recipe ID", true, "minecraft:oak_planks", "Registered crafting recipe identifier."),
                FlowParameterDefinition.integer("amount", "Crafts", true, "1", 1.0D, 16.0D, "Maximum craft operations per node.")
        ));
    }
}

final class RetryActionNode extends RobotApiFlowNodeDefinition {
    RetryActionNode() {
        super("RETRY_ACTION", FlowNodeCategory.ACTION, "Retry action", "repeat",
                "Retries one allowlisted robot action with bounded attempts and a per-attempt timeout.",
                "If all attempts fail, the Boolean result becomes false. Use an If node to branch into a recovery path.",
                "boolean", "retry_action", null, List.of(
                FlowParameterDefinition.enumeration("action", "Action", true, "move",
                        List.of("move", "move_to", "break", "place", "harvest", "home", "fix", "use"),
                        "Only these built-in actions can be retried."),
                FlowParameterDefinition.string("argument", "Argument", false, "", "Direction, item ID or x,y,z for move_to."),
                FlowParameterDefinition.integer("attempts", "Maximum attempts", true, "3", 1.0D, 5.0D, "Hard limit: five attempts."),
                FlowParameterDefinition.integer("timeout", "Timeout per attempt (seconds)", true, "10", 1.0D, 60.0D, "Hard limit: 60 seconds per attempt.")
        ));
    }
}

final class RecoverNode extends RobotApiFlowNodeDefinition {
    RecoverNode() {
        super("RECOVER", FlowNodeCategory.ACTION, "Recover robot", "life-buoy",
                "Runs a restricted recovery strategy after an action or retry has failed.",
                "Stop cancels the current robot action and wandering; Fix recenters the robot; Home returns to a charging station when available.",
                "boolean", "recover", null, List.of(
                FlowParameterDefinition.enumeration("strategy", "Strategy", true, "stop",
                        List.of("stop", "fix", "home"), "No arbitrary commands or block changes are accepted.")
        ));
    }
}

final class GpsMarkNode extends RobotApiFlowNodeDefinition {
    GpsMarkNode() {
        super("GPS_MARK", FlowNodeCategory.SENSOR, "Save GPS marker", "map-pin",
                "Stores the robot's current block position as a named, dimension-aware marker.",
                "Up to 16 markers are saved in config/navigation.json on this robot.",
                "boolean", "gps_mark", null, List.of(
                FlowParameterDefinition.string("name", "Marker name", true, "base", "1–32 letters, digits, underscores or hyphens.")
        ));
    }
}

final class GpsGetNode extends RobotApiFlowNodeDefinition {
    GpsGetNode() {
        super("GPS_GET", FlowNodeCategory.SENSOR, "Read GPS marker", "map-pinned",
                "Reads the JSON record for a saved marker, including its dimension and coordinates.",
                "The result is JSON text; an unknown marker returns null.",
                "string", "gps_get", null, List.of(
                FlowParameterDefinition.string("name", "Marker name", true, "base", "Name previously passed to GPS Mark.")
        ));
    }
}

final class RouteBeginNode extends RobotApiFlowNodeDefinition {
    RouteBeginNode() {
        super("ROUTE_BEGIN", FlowNodeCategory.MOVEMENT, "Start saved route", "route",
                "Creates or replaces a named route with the robot's current dimension-aware position.",
                "Each route can store up to 32 points on one horizontal Y level.",
                "boolean", "route_begin", null, List.of(
                FlowParameterDefinition.string("name", "Route name", true, "patrol", "1–32 letters, digits, underscores or hyphens.")
        ));
    }
}

final class RouteAddNode extends RobotApiFlowNodeDefinition {
    RouteAddNode() {
        super("ROUTE_ADD", FlowNodeCategory.MOVEMENT, "Add route point", "map-pin-plus",
                "Appends the current position to an existing route.",
                "A route cannot cross dimensions or change Y level; duplicate consecutive points are ignored.",
                "boolean", "route_add", null, List.of(
                FlowParameterDefinition.string("name", "Route name", true, "patrol", "Existing route to extend.")
        ));
    }
}

final class RouteFollowNode extends RobotApiFlowNodeDefinition {
    RouteFollowNode() {
        super("ROUTE_FOLLOW", FlowNodeCategory.MOVEMENT, "Follow saved route", "route",
                "Follows a saved route using collision-aware pathfinding.",
                "The robot must be in the route's dimension. Each point uses safe paths capped at 64 blocks; the first unreachable point stops the route.",
                "boolean", "route_follow", null, List.of(
                FlowParameterDefinition.string("name", "Route name", true, "patrol", "Existing route to follow."),
                FlowParameterDefinition.integer("timeout", "Timeout per step (seconds)", true, "30", 1.0D, 60.0D, "Maximum wait for each movement action.")
        ));
    }
}

final class RouteClearNode extends RobotApiFlowNodeDefinition {
    RouteClearNode() {
        super("ROUTE_CLEAR", FlowNodeCategory.MOVEMENT, "Delete saved route", "route-off",
                "Deletes one saved route without changing GPS markers.",
                "Returns false when the route does not exist.",
                "boolean", "route_clear", null, List.of(
                FlowParameterDefinition.string("name", "Route name", true, "patrol", "Route to delete.")
        ));
    }
}
