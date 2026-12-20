package dev.silverwall.programmablerobot.flow.runtime;

import java.util.Locale;

/** Small, deterministic troubleshooting hints for common Flow runtime failures. */
public final class FlowDiagnosticAdvisor {
    private FlowDiagnosticAdvisor() { }

    public static String suggestion(String message) {
        String value = message == null ? "" : message.toLowerCase(Locale.ROOT);
        if (value.contains("loop iteration budget exceeded")) {
            return "Reduce Repeat counts or make the While condition eventually become false.";
        }
        if (value.contains("upgrade") || value.contains("module required")) {
            return "Install the module required by this node in the robot's upgrade slots, then run again.";
        }
        if (value.contains("security") || value.contains("permission") || value.contains("not allowed")) {
            return "Check the robot's Security Lock owner and make sure this player can control it.";
        }
        if (value.contains("nameerror") || value.contains("not defined")) {
            return "Check the variable or name spelling. Declare workflow variables before using them.";
        }
        if (value.contains("typeerror") || value.contains("unsupported operand")) {
            return "Check the node parameters and make sure connected values have compatible types.";
        }
        if (value.contains("connection") || value.contains("port") || value.contains("merge")) {
            return "Reconnect this node using matching output and input ports. Control-flow branches must reach their matching Merge node.";
        }
        if (value.contains("parameter") || value.contains("expression") || value.contains("variable")) {
            return "Review this node's parameter values and variable names. Use the expected type and declare variables before referencing them.";
        }
        if (value.contains("unknown node") || value.contains("not registered")) {
            return "Remove this unknown node and add the equivalent node again from the RobOS Flow palette.";
        }
        if (value.contains("syntaxerror") || value.contains("indentationerror")) {
            return "This generated step could not be parsed. Reopen the workflow and validate its connections and parameters.";
        }
        if (value.contains("timeout") || value.contains("timed out")) {
            return "Try a shorter movement or wait action and check whether the robot can reach its target.";
        }
        if (value.contains("could not") || value.contains("failed") || value.contains("false")) {
            return "Check the robot's surroundings, inventory and required upgrades for this action.";
        }
        return "Inspect this node's parameters and the previous connection, then validate and run the workflow again.";
    }
}
