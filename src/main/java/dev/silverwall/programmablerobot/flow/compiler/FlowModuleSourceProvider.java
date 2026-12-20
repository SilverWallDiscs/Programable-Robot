package dev.silverwall.programmablerobot.flow.compiler;

/** Reads a module from the already-authorized robot workspace, using a normalized relative path. */
@FunctionalInterface
public interface FlowModuleSourceProvider {
    String read(String relativePath);
}
