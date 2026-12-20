package dev.silverwall.programmablerobot.mcp;

import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;

/** Owns the in-process MCP HTTP listener across Minecraft server lifecycle transitions. */
public final class RobotMcpServer {
    private static RobotMcpHttpTransport activeTransport;

    private RobotMcpServer() {}

    public static synchronized void start(MinecraftServer server) {
        stop();
        final RobotMcpConfig config;
        try {
            config = RobotMcpConfig.load(FabricLoader.getInstance().getConfigDir());
        } catch (IOException exception) {
            ProgrammableRobot.LOGGER.error("[RobOS MCP] Could not load MCP configuration.", exception);
            return;
        }

        if (!config.enabled()) {
            ProgrammableRobot.LOGGER.info(
                    "[RobOS MCP] Disabled. Set enabled=true in config/{}/{} to start the in-process server.",
                    RobotMcpConfig.DIRECTORY, RobotMcpConfig.CONFIG_FILE);
            return;
        }

        RobotMcpHttpTransport transport = null;
        try {
            transport = new RobotMcpHttpTransport(server, config);
            transport.start();
            activeTransport = transport;
            ProgrammableRobot.LOGGER.info(
                    "[RobOS MCP] In-process Streamable HTTP server listening on http://127.0.0.1:{}/mcp.",
                    config.httpPort());
        } catch (IOException | RuntimeException exception) {
            if (transport != null) {
                try {
                    transport.close();
                } catch (RuntimeException closeException) {
                    exception.addSuppressed(closeException);
                }
            }
            ProgrammableRobot.LOGGER.error(
                    "[RobOS MCP] Could not start the local MCP endpoint on port {}.",
                    config.httpPort(), exception);
        }
    }

    public static synchronized void stop() {
        if (activeTransport != null) {
            try {
                activeTransport.close();
            } catch (RuntimeException exception) {
                ProgrammableRobot.LOGGER.warn("[RobOS MCP] Error while closing the MCP server.", exception);
            } finally {
                activeTransport = null;
            }
        }
    }

    public static synchronized boolean isRunning() {
        return activeTransport != null;
    }
}
