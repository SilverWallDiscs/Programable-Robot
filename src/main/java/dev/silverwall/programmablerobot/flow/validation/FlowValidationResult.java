package dev.silverwall.programmablerobot.flow.validation;

import java.util.List;

public record FlowValidationResult(List<FlowDiagnostic> diagnostics) {
    public FlowValidationResult {
        diagnostics = diagnostics == null ? List.of() : List.copyOf(diagnostics);
    }

    public boolean hasErrors() {
        return diagnostics.stream().anyMatch(item -> item.severity() == FlowDiagnostic.Severity.ERROR);
    }

    public long errorCount() {
        return diagnostics.stream().filter(item -> item.severity() == FlowDiagnostic.Severity.ERROR).count();
    }

    public long warningCount() {
        return diagnostics.stream().filter(item -> item.severity() == FlowDiagnostic.Severity.WARNING).count();
    }
}
