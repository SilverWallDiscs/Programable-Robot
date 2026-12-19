package dev.silverwall.programmablerobot.flow.validation;

/** One actionable validator or compiler message. */
public record FlowDiagnostic(Severity severity, String code, String message,
                             String nodeId, String portId) {
    public enum Severity { ERROR, WARNING }

    public static FlowDiagnostic error(String code, String message, String nodeId, String portId) {
        return new FlowDiagnostic(Severity.ERROR, code, message, nodeId, portId);
    }

    public static FlowDiagnostic warning(String code, String message, String nodeId, String portId) {
        return new FlowDiagnostic(Severity.WARNING, code, message, nodeId, portId);
    }
}
