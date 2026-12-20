package dev.silverwall.programmablerobot.flow.runtime;

import dev.silverwall.programmablerobot.flow.compiler.FlowCompilationResult;
import dev.silverwall.programmablerobot.flow.compiler.FlowCompiler;
import dev.silverwall.programmablerobot.flow.compiler.FlowCompilerOptions;
import dev.silverwall.programmablerobot.flow.compiler.FlowModuleLimits;
import dev.silverwall.programmablerobot.flow.compiler.FlowModuleSourceProvider;
import dev.silverwall.programmablerobot.flow.model.FlowLimits;
import dev.silverwall.programmablerobot.flow.model.Workflow;
import dev.silverwall.programmablerobot.flow.registry.FlowNodeRegistry;
import dev.silverwall.programmablerobot.flow.serialization.FlowSerializer;

import java.nio.charset.StandardCharsets;

/**
 * Server-side trust boundary for running a serialized RobOS Flow workflow.
 * This class deliberately accepts only the versioned graph document, never generated Python.
 */
public final class FlowExecutionService {
    private FlowExecutionService() {}

    public record PreparedFlow(String storedDocument, FlowCompilationResult compilation) {}

    public static PreparedFlow prepare(String submittedDocument,
                                       FlowLimits limits,
                                       FlowCompilerOptions compilerOptions) {
        return prepare(submittedDocument, limits, compilerOptions, null, FlowModuleLimits.DEFAULT);
    }

    public static PreparedFlow prepare(String submittedDocument,
                                       FlowLimits limits,
                                       FlowCompilerOptions compilerOptions,
                                       FlowModuleSourceProvider moduleSourceProvider) {
        return prepare(submittedDocument, limits, compilerOptions,
                moduleSourceProvider, FlowModuleLimits.DEFAULT);
    }

    public static PreparedFlow prepare(String submittedDocument,
                                       FlowLimits limits,
                                       FlowCompilerOptions compilerOptions,
                                       FlowModuleSourceProvider moduleSourceProvider,
                                       FlowModuleLimits moduleLimits) {
        FlowLimits safeLimits = limits == null ? FlowLimits.DEFAULT : limits;
        FlowCompilerOptions safeOptions = compilerOptions == null
                ? FlowCompilerOptions.DEFAULT : compilerOptions;

        if (submittedDocument == null || submittedDocument.isBlank()) {
            throw new IllegalArgumentException("Workflow document is empty.");
        }
        int payloadBytes = submittedDocument.getBytes(StandardCharsets.UTF_8).length;
        if (payloadBytes > safeLimits.maxSerializedBytes()) {
            throw new IllegalArgumentException("Workflow payload exceeds the server byte limit of "
                    + safeLimits.maxSerializedBytes() + ".");
        }

        Workflow workflow = FlowSerializer.deserialize(submittedDocument, safeLimits);
        String normalizedDocument = FlowSerializer.serializeForStorage(workflow, safeLimits);
        FlowCompilationResult compilation = new FlowCompiler(
                FlowNodeRegistry.builtIns(), safeOptions, safeLimits,
                moduleSourceProvider, moduleLimits).compile(workflow);
        return new PreparedFlow(normalizedDocument, compilation);
    }
}
