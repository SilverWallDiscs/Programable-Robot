package dev.silverwall.programmablerobot.flow.compiler;

/** Resource limits for generated Flow programs. */
public record FlowCompilerOptions(int maxNestingDepth, int maxGeneratedCharacters) {
    public static final FlowCompilerOptions DEFAULT = new FlowCompilerOptions(48, 32_000);

    public FlowCompilerOptions {
        if (maxNestingDepth < 1 || maxGeneratedCharacters < 128) {
            throw new IllegalArgumentException("Invalid Flow compiler limits");
        }
    }
}
