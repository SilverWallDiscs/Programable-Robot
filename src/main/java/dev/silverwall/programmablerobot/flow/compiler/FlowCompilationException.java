package dev.silverwall.programmablerobot.flow.compiler;

import dev.silverwall.programmablerobot.flow.validation.FlowDiagnostic;

import java.util.List;

public final class FlowCompilationException extends IllegalArgumentException {
    private final List<FlowDiagnostic> diagnostics;

    public FlowCompilationException(List<FlowDiagnostic> diagnostics) {
        super(diagnostics == null || diagnostics.isEmpty()
                ? "Flow workflow could not be compiled."
                : diagnostics.stream().filter(item -> item.severity() == FlowDiagnostic.Severity.ERROR)
                .findFirst().map(FlowDiagnostic::message).orElse("Flow workflow could not be compiled."));
        this.diagnostics = diagnostics == null ? List.of() : List.copyOf(diagnostics);
    }

    public List<FlowDiagnostic> diagnostics() {
        return diagnostics;
    }
}
