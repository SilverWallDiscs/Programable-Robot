package dev.silverwall.programmablerobot.mcp;

import net.minecraft.server.MinecraftServer;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The only gateway from MCP worker threads to live Minecraft state.
 * All supplied callables run on the authoritative server thread.
 */
final class RobosMcpTaskQueue {
    private final MinecraftServer server;
    private final int timeoutMillis;

    RobosMcpTaskQueue(MinecraftServer server, int timeoutMillis) {
        this.server = server;
        this.timeoutMillis = timeoutMillis;
    }

    <T> T call(Callable<T> action) {
        if (server.isSameThread()) {
            try {
                return action.call();
            } catch (Exception exception) {
                throw propagate(exception);
            }
        }

        CompletableFuture<T> result = new CompletableFuture<>();
        try {
            server.execute(() -> {
                if (result.isCancelled()) return;
                try {
                    result.complete(action.call());
                } catch (Throwable throwable) {
                    result.completeExceptionally(throwable);
                }
            });
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Minecraft server is not accepting MCP tasks", exception);
        }

        try {
            return result.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException exception) {
            result.cancel(false);
            throw new IllegalStateException("Minecraft server task timed out", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            result.cancel(false);
            throw new IllegalStateException("Interrupted while waiting for the Minecraft server thread", exception);
        } catch (ExecutionException exception) {
            throw propagate(exception.getCause());
        }
    }

    private static RuntimeException propagate(Throwable throwable) {
        if (throwable instanceof RuntimeException runtimeException) return runtimeException;
        if (throwable instanceof Error error) throw error;
        return new IllegalStateException(throwable);
    }
}
