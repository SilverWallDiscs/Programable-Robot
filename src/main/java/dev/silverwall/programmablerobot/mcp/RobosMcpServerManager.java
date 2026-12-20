package dev.silverwall.programmablerobot.mcp;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;

/** Owns the in-process MCP listener across Minecraft server lifecycle transitions. */
public final class RobosMcpServerManager {
    private static RobosMcpHttpTransport activeTransport;

    private RobosMcpServerManager() {}

    public static synchronized void start(MinecraftServer server) {
        stop(server);
        final RobosMcpConfig config;
        try {
            config = RobosMcpConfig.load();
        } catch (IOException exception) {
            ProgrammableRobot.LOGGER.error("[RobOS MCP] Could not load MCP configuration.", exception);
            return;
        }

        if (!config.enabled()) {
            ProgrammableRobot.LOGGER.info("[RobOS MCP] Disabled. Set enabled=true in config/programmable_robot_mcp.properties to start it.");
            return;
        }

        RobosMcpHttpTransport transport = null;
        try {
            transport = new RobosMcpHttpTransport(server, config);
            transport.start();
            activeTransport = transport;
            ProgrammableRobot.LOGGER.info("[RobOS MCP] Listening on http://127.0.0.1:{}/mcp (Streamable HTTP, read-only tools).",
                    config.port());
        } catch (IOException | RuntimeException exception) {
            if (transport != null) transport.close();
            ProgrammableRobot.LOGGER.error("[RobOS MCP] Failed to start the local listener on port {}.",
                    config.port(), exception);
        }
    }

    public static synchronized void stop(MinecraftServer server) {
        if (activeTransport != null) {
            try {
                activeTransport.close();
            } catch (RuntimeException exception) {
                ProgrammableRobot.LOGGER.warn("[RobOS MCP] Error while closing the listener.", exception);
            } finally {
                activeTransport = null;
            }
        }
    }

    public static synchronized boolean isRunning() {
        return activeTransport != null;
    }
}
