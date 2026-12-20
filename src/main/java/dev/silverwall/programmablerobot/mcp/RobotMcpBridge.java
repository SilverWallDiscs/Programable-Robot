package dev.silverwall.programmablerobot.mcp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.silverwall.programmablerobot.ProgrammableRobot;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Loopback-only authenticated RPC bridge. The MCP SDK runs in a separate companion JVM. */
public final class RobotMcpBridge {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final int MAX_REQUEST_BYTES = 64 * 1024;
    private static final int MAX_RESPONSE_BYTES = 512 * 1024;
    private static final long SERVER_THREAD_TIMEOUT_SECONDS = 4L;

    private static volatile MinecraftServer minecraftServer;
    private static volatile RobotMcpConfig configuration;
    private static volatile HttpServer httpServer;
    private static volatile ExecutorService httpExecutor;
    private static volatile byte[] bridgeSecret;
    private static volatile RobotMcpRateLimiter rateLimiter;

    private RobotMcpBridge() { }

    public static synchronized void start(MinecraftServer server) {
        stop();
        try {
            RobotMcpConfig config = RobotMcpConfig.load(FabricLoader.getInstance().getConfigDir());
            if (!config.enabled()) {
                ProgrammableRobot.LOGGER.info("RobOS MCP bridge is disabled. Edit config/{} to opt in.",
                        RobotMcpConfig.DIRECTORY + "/" + RobotMcpConfig.CONFIG_FILE);
                return;
            }

            Path secretPath = FabricLoader.getInstance().getConfigDir()
                    .resolve(RobotMcpConfig.DIRECTORY).resolve(RobotMcpConfig.SECRET_FILE);
            String secret = Files.readString(secretPath, StandardCharsets.US_ASCII).strip();
            if (secret.length() < 40 || secret.length() > 128) {
                throw new IOException("RobOS MCP bridge secret is missing or malformed.");
            }

            HttpServer local = HttpServer.create(new InetSocketAddress(
                    InetAddress.getByName("127.0.0.1"), config.bridgePort()), 0);
            ExecutorService executor = Executors.newFixedThreadPool(2, runnable -> {
                Thread thread = new Thread(runnable, "RobOS-MCP-Bridge");
                thread.setDaemon(true);
                return thread;
            });
            local.createContext("/bridge/v1/", exchange -> handle(exchange, config));
            local.setExecutor(executor);
            minecraftServer = server;
            configuration = config;
            bridgeSecret = secret.getBytes(StandardCharsets.US_ASCII);
            rateLimiter = new RobotMcpRateLimiter(config.requestsPerMinute());
            httpExecutor = executor;
            httpServer = local;
            local.start();
            ProgrammableRobot.LOGGER.info("RobOS MCP local bridge listening on 127.0.0.1:{} (MCP remains disabled for external clients until a companion is configured).",
                    config.bridgePort());
        } catch (Exception exception) {
            stop();
            ProgrammableRobot.LOGGER.error("Could not start the opt-in RobOS MCP bridge.", exception);
        }
    }

    public static synchronized void stop() {
        HttpServer current = httpServer;
        httpServer = null;
        if (current != null) {
            try { current.stop(0); } catch (RuntimeException ignored) { }
        }
        ExecutorService executor = httpExecutor;
        httpExecutor = null;
        if (executor != null) executor.shutdownNow();
        minecraftServer = null;
        configuration = null;
        bridgeSecret = null;
        rateLimiter = null;
    }

    private static void handle(HttpExchange exchange, RobotMcpConfig config) throws IOException {
        try (exchange) {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                send(exchange, 405, Map.of("error", "POST required."));
                return;
            }
            if (exchange.getRemoteAddress() == null || exchange.getRemoteAddress().getAddress() == null
                    || !exchange.getRemoteAddress().getAddress().isLoopbackAddress()) {
                send(exchange, 403, Map.of("error", "Loopback clients only."));
                return;
            }
            if (exchange.getRequestHeaders().containsKey("Origin")) {
                send(exchange, 403, Map.of("error", "Browser Origin requests are not accepted by the local bridge."));
                return;
            }
            String host = exchange.getRequestHeaders().getFirst("Host");
            if (!validHost(host, config.bridgePort())) {
                send(exchange, 403, Map.of("error", "Host header is not a permitted loopback address."));
                return;
            }
            if (!secureEquals(exchange.getRequestHeaders().getFirst("X-RobOS-Bridge-Secret"), bridgeSecret)) {
                send(exchange, 403, Map.of("error", "Bridge authentication failed."));
                return;
            }

            String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
            if (contentType == null || !contentType.toLowerCase(java.util.Locale.ROOT).startsWith("application/json")) {
                send(exchange, 415, Map.of("error", "Content-Type must be application/json."));
                return;
            }
            byte[] body;
            try { body = readBody(exchange); }
            catch (IOException exception) {
                send(exchange, 413, Map.of("error", safeMessage(exception.getMessage())));
                return;
            }
            JsonObject request;
            try {
                request = JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (RuntimeException exception) {
                send(exchange, 400, Map.of("error", "Request body must be a JSON object."));
                return;
            }

            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            String token = bearer(auth);
            RobotMcpPrincipal principal = config.authenticate(token);
            if (principal == null) {
                send(exchange, 401, Map.of("error", "MCP access token is invalid or the bridge is disabled."));
                return;
            }
            if (!"/bridge/v1/auth".equals(exchange.getRequestURI().getPath())
                    && !rateLimiter.tryAcquire(principal.id(), System.currentTimeMillis())) {
                send(exchange, 429, Map.of("error", "MCP request rate limit exceeded."));
                return;
            }

            String path = exchange.getRequestURI().getPath();
            if ("/bridge/v1/auth".equals(path)) {
                send(exchange, 200, Map.of("ok", true, "principal", principal.id(),
                        "scopes", principal.scopes().stream().sorted().toList(),
                        "robot_allowlist_size", principal.robotUuids().size()));
                return;
            }
            if (!"/bridge/v1/call".equals(path)) {
                send(exchange, 404, Map.of("error", "Unknown bridge endpoint."));
                return;
            }

            String tool = request.has("tool") && request.get("tool").isJsonPrimitive()
                    ? request.get("tool").getAsString() : "";
            JsonObject arguments = request.has("arguments") && request.get("arguments").isJsonObject()
                    ? request.getAsJsonObject("arguments") : new JsonObject();
            MinecraftServer server = minecraftServer;
            RobotMcpConfig currentConfig = configuration;
            if (server == null || currentConfig == null) {
                send(exchange, 503, Map.of("error", "Minecraft server is not available."));
                return;
            }

            CompletableFuture<Object> result = new CompletableFuture<>();
            server.execute(() -> {
                try {
                    result.complete(RobotMcpService.dispatch(server, currentConfig, principal, tool, arguments));
                } catch (Throwable throwable) {
                    result.completeExceptionally(throwable);
                }
            });
            try {
                Object value = result.get(SERVER_THREAD_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                send(exchange, 200, Map.of("ok", true, "result", value == null ? Map.of() : value));
            } catch (java.util.concurrent.TimeoutException exception) {
                send(exchange, 503, Map.of("error", "Minecraft server thread did not accept the request before timeout."));
            } catch (Exception exception) {
                Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                int status = cause instanceof SecurityException ? 403 : 400;
                send(exchange, status, Map.of("error", safeMessage(cause.getMessage())));
            }
        }
    }

    private static byte[] readBody(HttpExchange exchange) throws IOException {
        String header = exchange.getRequestHeaders().getFirst("Content-Length");
        if (header != null) {
            try {
                if (Long.parseLong(header) > MAX_REQUEST_BYTES) throw new IOException("Request body exceeds 64 KiB.");
            } catch (NumberFormatException exception) {
                throw new IOException("Invalid Content-Length header.");
            }
        }
        try (var input = exchange.getRequestBody();
             var output = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int total = 0;
            int read;
            while ((read = input.read(buffer)) >= 0) {
                total += read;
                if (total > MAX_REQUEST_BYTES) throw new IOException("Request body exceeds 64 KiB.");
                output.write(buffer, 0, read);
            }
            return output.toByteArray();
        }
    }

    private static void send(HttpExchange exchange, int status, Object response) throws IOException {
        byte[] bytes = GSON.toJson(response).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_RESPONSE_BYTES) {
            status = 413;
            bytes = GSON.toJson(Map.of("error", "MCP bridge response exceeds its 512 KiB limit.")).getBytes(StandardCharsets.UTF_8);
        }
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static boolean validHost(String host, int port) {
        return host != null && (host.equalsIgnoreCase("127.0.0.1:" + port)
                || host.equalsIgnoreCase("localhost:" + port));
    }

    private static boolean secureEquals(String supplied, byte[] expected) {
        if (supplied == null || expected == null) return false;
        return MessageDigest.isEqual(supplied.getBytes(StandardCharsets.US_ASCII), expected);
    }

    private static String bearer(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) return "";
        return authorization.substring(7).strip();
    }

    private static String safeMessage(String message) {
        if (message == null || message.isBlank()) return "MCP request failed.";
        String safe = message.replace('\r', ' ').replace('\n', ' ');
        return safe.substring(0, Math.min(safe.length(), 240));
    }
}
