package dev.silverwall.programmablerobot.mcp;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.silverwall.programmablerobot.ProgrammableRobot;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.modern.JsonRpc;
import io.modelcontextprotocol.modern.JsonRpc.JSONRPCMessage;
import io.modelcontextprotocol.modern.JsonRpc.JSONRPCNotification;
import io.modelcontextprotocol.modern.JsonRpc.JSONRPCRequest;
import io.modelcontextprotocol.modern.JsonRpc.JSONRPCResponse;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.McpSchema.ErrorCodes;
import io.modelcontextprotocol.modern.server.McpHeaders;
import io.modelcontextprotocol.modern.server.McpServer;
import io.modelcontextprotocol.modern.server.McpTransportResponse;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Stateless 2026-07-28 Streamable HTTP endpoint implemented on the JDK HTTP server.
 * It delegates JSON-RPC and MCP feature dispatch to the official Java SDK.
 */
final class RobosMcpHttpTransport implements AutoCloseable {
    private static final String ENDPOINT = "/mcp";
    private static final String PRINCIPAL_CONTEXT_KEY = RobosMcpToolRepository.PRINCIPAL_CONTEXT_KEY;

    private final RobosMcpConfig config;
    private final McpServer mcpServer;
    private final McpJsonMapper jsonMapper;
    private final RobosMcpRequestLimiter rateLimiter;
    private final Semaphore inFlight;
    private final ThreadPoolExecutor executor;
    private final ScheduledExecutorService requestDeadlines;
    private HttpServer httpServer;
    private volatile boolean running;

    RobosMcpHttpTransport(net.minecraft.server.MinecraftServer minecraftServer, RobosMcpConfig config) {
        this.config = config;
        this.jsonMapper = McpJsonDefaults.getMapper();
        this.rateLimiter = new RobosMcpRequestLimiter(config.maxRequestsPerMinute());
        this.inFlight = new Semaphore(config.maxInFlight());
        this.executor = createExecutor(config.maxInFlight());
        this.requestDeadlines = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "RobOS-MCP-Request-Deadlines");
            thread.setDaemon(true);
            return thread;
        });
        this.mcpServer = McpServer.builder()
                .serverInfo(McpSchema.Implementation.builder("robos-mcp", "3.6.0")
                        .title("RobOS MCP Server")
                        .description("In-process, read-only MCP access to permitted Programmable Robot entities.")
                        .build())
                .instructions("Use robot UUIDs as identifiers. Only explicitly allowlisted, loaded robots are visible. "
                        + "The server does not expose arbitrary Python, shell, host filesystem or world-editing tools.")
                .feature(io.modelcontextprotocol.modern.server.feature.ToolsFeature.ofSync(
                        new RobosMcpToolRepository(minecraftServer, config)))
                .build();
    }

    void start() throws IOException {
        if (running) return;
        InetAddress loopback = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
        HttpServer created = HttpServer.create(new InetSocketAddress(loopback, config.port()), 16);
        created.createContext(ENDPOINT, this::handle);
        created.setExecutor(executor);
        this.httpServer = created;
        created.start();
        this.running = true;
    }

    private static ThreadPoolExecutor createExecutor(int maxInFlight) {
        AtomicInteger threadNumber = new AtomicInteger();
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "RobOS-MCP-HTTP-" + threadNumber.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
        return new ThreadPoolExecutor(Math.min(2, maxInFlight), maxInFlight, 30L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(maxInFlight * 2), factory, new ThreadPoolExecutor.AbortPolicy());
    }

    private void handle(HttpExchange exchange) {
        boolean acquired = false;
        long deadlineMillis = config.requestTimeoutMillis() + 1_000L;
        final ScheduledFuture<?> deadline;
        try {
            deadline = requestDeadlines.schedule(() -> {
                try {
                    exchange.close();
                } catch (RuntimeException ignored) {
                    // The exchange may already be closed by a normal response.
                }
            }, deadlineMillis, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException exception) {
            exchange.close();
            return;
        }
        try {
            if (!ENDPOINT.equals(exchange.getRequestURI().getPath())) {
                sendText(exchange, 404, "MCP endpoint not found.");
                return;
            }

            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", "POST");
                sendText(exchange, 405, "RobOS MCP accepts POST requests only.");
                return;
            }

            if (exchange.getRemoteAddress() == null
                    || exchange.getRemoteAddress().getAddress() == null
                    || !exchange.getRemoteAddress().getAddress().isLoopbackAddress()) {
                sendText(exchange, 403, "Loopback connections only.");
                return;
            }

            String host = singleHeader(exchange.getRequestHeaders(), "Host");
            if (!RobosMcpSecurity.isAllowedHost(host, config.port())) {
                sendText(exchange, 403, "Invalid Host header.");
                return;
            }

            List<String> origins = exchange.getRequestHeaders().get("Origin");
            if (origins != null && (origins.size() != 1
                    || !RobosMcpSecurity.isAllowedOrigin(origins.getFirst(), config.port()))) {
                sendText(exchange, 403, "Invalid Origin header.");
                return;
            }

            // Count failed authentication attempts too, so the bearer check cannot be brute-forced.
            if (!rateLimiter.tryAcquire()) {
                sendText(exchange, 429, "RobOS MCP request rate limit exceeded.");
                return;
            }

            if (!RobosMcpRequestLimiterToken.check(
                    singleHeader(exchange.getRequestHeaders(), "Authorization"), config.tokenDigest())) {
                ProgrammableRobot.LOGGER.warn("[RobOS MCP] Rejected an unauthenticated request from loopback.");
                exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer");
                sendText(exchange, 401, "Missing or invalid bearer token.");
                return;
            }

            if (!RobosMcpSecurity.hasRequiredAcceptTypes(joinedHeader(exchange.getRequestHeaders(), "Accept"))) {
                sendText(exchange, 406, "Accept must include application/json and text/event-stream.");
                return;
            }

            String contentType = singleHeader(exchange.getRequestHeaders(), "Content-Type");
            if (contentType == null || !contentType.split(";", 2)[0].strip().equalsIgnoreCase("application/json")) {
                sendText(exchange, 415, "Content-Type must be application/json.");
                return;
            }

            if (!inFlight.tryAcquire()) {
                sendText(exchange, 503, "RobOS MCP is at its concurrent request limit.");
                return;
            }
            acquired = true;

            String contentLength = singleHeader(exchange.getRequestHeaders(), "Content-Length");
            if (contentLength != null) {
                try {
                    if (Long.parseLong(contentLength) > config.maxRequestBytes()) {
                        sendText(exchange, 413, "MCP request body is too large.");
                        return;
                    }
                } catch (NumberFormatException exception) {
                    sendText(exchange, 400, "Invalid Content-Length.");
                    return;
                }
            }

            byte[] body;
            try (InputStream input = exchange.getRequestBody()) {
                body = input.readNBytes(config.maxRequestBytes() + 1);
            }
            if (body.length > config.maxRequestBytes()) {
                sendText(exchange, 413, "MCP request body is too large.");
                return;
            }

            JSONRPCMessage message;
            try {
                message = JsonRpc.deserializeMessage(jsonMapper, new String(body, StandardCharsets.UTF_8));
            } catch (JsonRpc.InvalidMessageException exception) {
                writeJson(exchange, 400, JSONRPCResponse.error(exception.id(),
                        new JSONRPCResponse.JSONRPCError(ErrorCodes.INVALID_REQUEST, "Invalid JSON-RPC message")));
                return;
            } catch (IOException exception) {
                writeJson(exchange, 400, JSONRPCResponse.error(null,
                        new JSONRPCResponse.JSONRPCError(ErrorCodes.PARSE_ERROR, "Parse error")));
                return;
            }

            McpTransportContext transportContext = McpTransportContext.create(Map.of(
                    McpHeaders.TRANSPORT_CONTEXT_KEY, McpHeaders.NOT_MIRRORED,
                    PRINCIPAL_CONTEXT_KEY, config.principalUuid().toString()
            ));

            if (message instanceof JSONRPCNotification notification) {
                String mismatch = validateRequestHeaders(
                        exchange.getRequestHeaders(), notification.method(), notification.params());
                if (mismatch != null) {
                    sendText(exchange, 400, mismatch);
                    return;
                }
                mcpServer.handleNotification(transportContext, notification)
                        .block(Duration.ofMillis(config.requestTimeoutMillis()));
                exchange.sendResponseHeaders(202, -1);
                return;
            }

            if (!(message instanceof JSONRPCRequest request)) {
                writeJson(exchange, 400, JSONRPCResponse.error(null,
                        new JSONRPCResponse.JSONRPCError(ErrorCodes.INVALID_REQUEST,
                                "The MCP endpoint accepts JSON-RPC requests or notifications only.")));
                return;
            }

            String mismatch = validateRequestHeaders(exchange.getRequestHeaders(), request);
            if (mismatch != null) {
                writeJson(exchange, 400, JSONRPCResponse.error(request.id(),
                        new JSONRPCResponse.JSONRPCError(ErrorCodes.HEADER_MISMATCH, mismatch)));
                return;
            }

            McpTransportResponse response = mcpServer.handleBlocking(transportContext, request)
                    .block(Duration.ofMillis(config.requestTimeoutMillis()));
            if (response == null) {
                sendText(exchange, 504, "MCP request timed out.");
            } else if (response instanceof McpTransportResponse.Result result) {
                writeJson(exchange, 200, result.response());
            } else if (response instanceof McpTransportResponse.Error error) {
                writeJson(exchange, statusFor(error.response()), error.response());
            } else if (response instanceof McpTransportResponse.Streaming streaming) {
                writeEventStream(exchange, streaming);
            } else {
                sendText(exchange, 500, "Unsupported MCP transport response.");
            }
        } catch (Throwable throwable) {
            if (throwable instanceof IllegalStateException && throwable.getCause()
                    instanceof java.util.concurrent.TimeoutException) {
                sendTextQuietly(exchange, 504, "MCP request timed out.");
                return;
            }
            ProgrammableRobot.LOGGER.warn("[RobOS MCP] HTTP request failed: {}",
                    throwable.getClass().getSimpleName());
            sendTextQuietly(exchange, 500, "RobOS MCP could not complete the request.");
        } finally {
            deadline.cancel(false);
            if (acquired) inFlight.release();
            exchange.close();
        }
    }

    private String validateRequestHeaders(Headers headers, JSONRPCRequest request) {
        return validateRequestHeaders(headers, request.method(), request.params());
    }

    private String validateRequestHeaders(Headers headers, String method, Object rawParams) {
        String methodHeader = singleHeader(headers, "Mcp-Method");
        if (methodHeader == null || !methodHeader.equals(method)) {
            return "Mcp-Method must match the JSON-RPC method.";
        }

        String protocolHeader = singleHeader(headers, "MCP-Protocol-Version");
        Map<?, ?> params = rawParams instanceof Map<?, ?> map ? map : Map.of();
        Object metaValue = params.get("_meta");
        Map<?, ?> meta = metaValue instanceof Map<?, ?> map ? map : Map.of();
        Object bodyVersion = meta.get("io.modelcontextprotocol/protocolVersion");
        if (protocolHeader == null || !(bodyVersion instanceof String version)
                || !protocolHeader.equals(version)) {
            return "MCP-Protocol-Version must match _meta.io.modelcontextprotocol/protocolVersion.";
        }

        String mirroredName = null;
        if ("tools/call".equals(method) || "prompts/get".equals(method)) {
            Object name = params.get("name");
            if (name instanceof String value) mirroredName = value;
        } else if ("resources/read".equals(method)) {
            Object uri = params.get("uri");
            if (uri instanceof String value) mirroredName = value;
        }

        if (mirroredName != null) {
            String nameHeader = singleHeader(headers, "Mcp-Name");
            if (!mirroredName.equals(nameHeader)) return "Mcp-Name must match the request primitive name.";
        } else if (requiresNameHeader(method)) {
            return "Mcp-Name is required for this MCP method.";
        }
        return null;
    }

    private static boolean requiresNameHeader(String method) {
        return "tools/call".equals(method) || "prompts/get".equals(method) || "resources/read".equals(method);
    }

    private static int statusFor(JSONRPCResponse response) {
        if (response.error() == null || response.error().code() == null) return 200;
        return switch (response.error().code()) {
            case ErrorCodes.METHOD_NOT_FOUND -> 404;
            case ErrorCodes.INVALID_REQUEST, ErrorCodes.INVALID_PARAMS,
                    ErrorCodes.HEADER_MISMATCH, ErrorCodes.UNSUPPORTED_PROTOCOL_VERSION -> 400;
            case ErrorCodes.INTERNAL_ERROR -> 500;
            default -> 200;
        };
    }

    private void writeJson(HttpExchange exchange, int status, Object response) throws IOException {
        byte[] body = jsonMapper.writeValueAsString(response).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(body);
        }
    }

    private void writeEventStream(HttpExchange exchange, McpTransportResponse.Streaming streaming)
            throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache, no-transform");
        exchange.getResponseHeaders().set("X-Accel-Buffering", "no");
        exchange.sendResponseHeaders(200, 0);
        try (OutputStream output = exchange.getResponseBody()) {
            streaming.messages().doOnNext(message -> {
                try {
                    String json = jsonMapper.writeValueAsString(message);
                    output.write(("event: message\ndata: " + json + "\n\n").getBytes(StandardCharsets.UTF_8));
                    output.flush();
                } catch (IOException exception) {
                    throw new IllegalStateException("MCP stream write failed", exception);
                }
            }).blockLast();
        } catch (RuntimeException exception) {
            ProgrammableRobot.LOGGER.debug("[RobOS MCP] An SSE response ended early: {}",
                    exception.getClass().getSimpleName());
        }
    }

    private static String singleHeader(Headers headers, String name) {
        List<String> values = headers.get(name);
        return values == null || values.size() != 1 ? null : values.getFirst();
    }

    private static String joinedHeader(Headers headers, String name) {
        List<String> values = headers.get(name);
        return values == null || values.isEmpty() ? null : String.join(",", values);
    }

    private static void sendText(HttpExchange exchange, int status, String message) throws IOException {
        byte[] body = message.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(body);
        }
    }

    private static void sendTextQuietly(HttpExchange exchange, int status, String message) {
        try {
            sendText(exchange, status, message);
        } catch (IOException | IllegalStateException ignored) {
            // A response may already have been committed or the client may have disconnected.
        }
    }

    @Override
    public void close() {
        running = false;
        if (httpServer != null) {
            try {
                httpServer.stop(0);
            } catch (RuntimeException exception) {
                ProgrammableRobot.LOGGER.debug("[RobOS MCP] HTTP listener was already stopped.");
            } finally {
                httpServer = null;
            }
        }
        mcpServer.closeGracefully();
        requestDeadlines.shutdownNow();
        executor.shutdownNow();
    }
}

/** Keeps the bearer comparison in one small testable place. */
final class RobosMcpRequestLimiterToken {
    private RobosMcpRequestLimiterToken() {}

    static boolean check(String authorization, byte[] digest) {
        return RobosMcpSecurity.isBearerTokenValid(authorization, digest);
    }
}
