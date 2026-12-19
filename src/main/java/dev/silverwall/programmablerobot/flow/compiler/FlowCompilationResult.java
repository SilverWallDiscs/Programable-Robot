package dev.silverwall.programmablerobot.flow.compiler;

import dev.silverwall.programmablerobot.flow.validation.FlowDiagnostic;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;

/** Compiled Python and a one-based generated-line to workflow-node source map. */
public record FlowCompilationResult(String source, NavigableMap<Integer, String> lineToNodeId,
                                    List<FlowDiagnostic> diagnostics) {
    public FlowCompilationResult {
        source = source == null ? "" : source;
        lineToNodeId = Collections.unmodifiableNavigableMap(new TreeMap<>(
                lineToNodeId == null ? Map.of() : lineToNodeId));
        diagnostics = diagnostics == null ? List.of() : List.copyOf(diagnostics);
    }

    public Optional<String> nodeIdForLine(int oneBasedLine) {
        Map.Entry<Integer, String> entry = lineToNodeId.floorEntry(oneBasedLine);
        return entry == null ? Optional.empty() : Optional.ofNullable(entry.getValue());
    }
}
