package dev.silverwall.programmablerobot.mcp;

import net.minecraft.server.MinecraftServer;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The single gateway from MCP worker threads to live Minecraft state.
 * The task is always executed by the authoritative Minecraft server thread.
 */
final class RobotMcpServerTaskQueue {
    private final MinecraftServer server;
    private final long timeoutMillis;

    RobotMcpServerTaskQueue(MinecraftServer server, long timeoutMillis) {
        this.server = server;
        this.timeoutMillis = Math.max(250L, Math.min(30_000L, timeoutMillis));
    }

    <T> T call(Callable<T> action) {
        if (server.isSameThread()) {
            return invoke(action);
        }

        CompletableFuture<T> result = new CompletableFuture<>();
        try {
            server.execute(() -> {
                // A timed-out request that was still queued must not mutate the world later.
                if (result.isCancelled()) return;
                try {
                    result.complete(action.call());
                } catch (Throwable throwable) {
                    result.completeExceptionally(throwable);
                }
            });
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Minecraft server is not accepting MCP tasks.", exception);
        }

        try {
            return result.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException exception) {
            result.cancel(false);
            throw new IllegalStateException("Minecraft server task exceeded the MCP dispatch timeout.", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            result.cancel(false);
            throw new IllegalStateException("MCP request was interrupted while waiting for the Minecraft server.", exception);
        } catch (ExecutionException exception) {
            throw propagate(exception.getCause());
        }
    }

    private static <T> T invoke(Callable<T> action) {
        try {
            return action.call();
        } catch (Exception exception) {
            throw propagate(exception);
        }
    }

    private static RuntimeException propagate(Throwable throwable) {
        if (throwable instanceof RuntimeException runtimeException) return runtimeException;
        if (throwable instanceof Error error) throw error;
        return new IllegalStateException(throwable);
    }
}
