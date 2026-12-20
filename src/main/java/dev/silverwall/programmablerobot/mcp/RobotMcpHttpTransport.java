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
import io.modelcontextprotocol.modern.server.feature.PromptsFeature;
import io.modelcontextprotocol.modern.server.feature.ResourcesFeature;
import io.modelcontextprotocol.modern.server.feature.ToolsFeature;
import net.minecraft.server.MinecraftServer;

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
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * In-process Streamable HTTP adapter. MCP requests are authenticated here and
 * dispatched through the official SDK; live Minecraft operations use the server task queue.
 */
final class RobotMcpHttpTransport implements AutoCloseable {
    private static final String ENDPOINT = "/mcp";
    private static final int MAX_REQUEST_BYTES = 64 * 1024;
    private static final int MAX_RESPONSE_BYTES = 512 * 1024;
    private static final int MAX_IN_FLIGHT = 8;
    private static final long REQUEST_DEADLINE_MILLIS = 7_000L;
    private static final long DISPATCH_TIMEOUT_MILLIS = 5_000L;

    private final RobotMcpConfig config;
    private final MinecraftServer minecraftServer;
    private final McpJsonMapper jsonMapper = McpJsonDefaults.getMapper();
    private final McpServer mcpServer;
    private final RobotMcpRateLimiter rateLimiter;
    private final RobotMcpRateLimiter invalidAuthLimiter = new RobotMcpRateLimiter(30);
    private final Semaphore inFlight = new Semaphore(MAX_IN_FLIGHT);
    private final ThreadPoolExecutor httpExecutor;
    private final ScheduledExecutorService requestDeadlines;
    private HttpServer httpServer;
    private volatile boolean running;

    RobotMcpHttpTransport(MinecraftServer minecraftServer, RobotMcpConfig config) {
        this.minecraftServer = minecraftServer;
        this.config = config;
        this.rateLimiter = new RobotMcpRateLimiter(config.requestsPerMinute());
        this.httpExecutor = createHttpExecutor();
        this.requestDeadlines = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "RobOS-MCP-Deadlines");
            thread.setDaemon(true);
            return thread;
        });

        RobotMcpRepositories repositories = new RobotMcpRepositories(minecraftServer, config);
        String version = ProgrammableRobot.class.getPackage().getImplementationVersion();
        if (version == null || version.isBlank()) version = "3.9.0";
        this.mcpServer = McpServer.builder()
                .serverInfo(McpSchema.Implementation.builder("programmable-robot", version)
                        .title("RobOS MCP Server")
                        .description("In-process, scoped access to Programmable Robot.")
                        .build())
                .instructions("""
                        Access only robots explicitly allowlisted to the supplied MCP token.
                        All reads and actions are checked again by the Minecraft server, including its Security Lock.
                        Prefer read-only tools. Workflow runs and stops require explicit server opt-in, a matching token scope,
                        confirm=true and a human-readable reason. Never request arbitrary Python, shell or host filesystem access.
                        """)
                .feature(ToolsFeature.ofSync(repositories.tools()))
                .feature(ResourcesFeature.ofSync(repositories.resources()))
                .feature(PromptsFeature.ofSync(repositories.prompts()))
                .build();
    }

    synchronized void start() throws IOException {
        if (running) return;
        InetAddress loopback = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
        HttpServer created = HttpServer.create(new InetSocketAddress(loopback, config.httpPort()), 16);
        created.createContext(ENDPOINT, this::handle);
        created.setExecutor(httpExecutor);
        this.httpServer = created;
        created.start();
        this.running = true;
    }

    private static ThreadPoolExecutor createHttpExecutor() {
        AtomicInteger sequence = new AtomicInteger();
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "RobOS-MCP-HTTP-" + sequence.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
        return new ThreadPoolExecutor(2, 4, 30L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(16), factory, new ThreadPoolExecutor.AbortPolicy());
    }

    private void handle(HttpExchange exchange) {
        boolean acquired = false;
        final ScheduledFuture<?> deadline;
        try {
            deadline = requestDeadlines.schedule(() -> {
                try {
                    exchange.close();
                } catch (RuntimeException ignored) {
                    // The exchange may have completed normally.
                }
            }, REQUEST_DEADLINE_MILLIS, TimeUnit.MILLISECONDS);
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
            if (exchange.getRemoteAddress() == null || exchange.getRemoteAddress().getAddress() == null
                    || !exchange.getRemoteAddress().getAddress().isLoopbackAddress()) {
                sendText(exchange, 403, "Loopback MCP connections only.");
                return;
            }

            String host = singleHeader(exchange.getRequestHeaders(), "Host");
            if (!RobotMcpHttpSecurity.validHost(host, config.httpPort())) {
                sendText(exchange, 403, "Invalid Host header.");
                return;
            }
            List<String> origins = exchange.getRequestHeaders().get("Origin");
            if (origins != null && (origins.size() != 1
                    || !RobotMcpHttpSecurity.validOrigin(origins.getFirst(), config.httpPort()))) {
                sendText(exchange, 403, "Invalid Origin header.");
                return;
            }

            // Authenticate before parsing JSON. Invalid-token requests still consume
            // a bounded HTTP worker and cannot reach MCP dispatch.
            String bearer = RobotMcpHttpSecurity.bearer(
                    singleHeader(exchange.getRequestHeaders(), "Authorization"));
            RobotMcpPrincipal principal = config.authenticate(bearer);
            if (principal == null) {
                long now = System.currentTimeMillis();
                if (!invalidAuthLimiter.tryAcquire("unauthenticated-loopback", now)) {
                    sendText(exchange, 429, "Too many unauthenticated MCP requests.");
                    return;
                }
                ProgrammableRobot.LOGGER.warn("[RobOS MCP] Rejected an unauthenticated loopback request.");
                exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer");
                sendText(exchange, 401, "MCP bearer token is missing or invalid.");
                return;
            }
            if (!rateLimiter.tryAcquire(principal.id(), System.currentTimeMillis())) {
                sendText(exchange, 429, "RobOS MCP request rate limit exceeded.");
                return;
            }

            if (!RobotMcpHttpSecurity.acceptsRequiredMediaTypes(
                    joinedHeader(exchange.getRequestHeaders(), "Accept"))) {
                sendText(exchange, 406, "Accept must include application/json and text/event-stream.");
                return;
            }
            String contentType = singleHeader(exchange.getRequestHeaders(), "Content-Type");
            if (contentType == null
                    || !contentType.split(";", 2)[0].strip().equalsIgnoreCase("application/json")) {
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
                    if (Long.parseLong(contentLength) > MAX_REQUEST_BYTES) {
                        sendText(exchange, 413, "MCP request body exceeds 64 KiB.");
                        return;
                    }
                } catch (NumberFormatException exception) {
                    sendText(exchange, 400, "Invalid Content-Length header.");
                    return;
                }
            }

            byte[] body;
            try (InputStream input = exchange.getRequestBody()) {
                body = input.readNBytes(MAX_REQUEST_BYTES + 1);
            }
            if (body.length > MAX_REQUEST_BYTES) {
                sendText(exchange, 413, "MCP request body exceeds 64 KiB.");
                return;
            }

            JSONRPCMessage message;
            try {
                message = JsonRpc.deserializeMessage(jsonMapper, new String(body, StandardCharsets.UTF_8));
            } catch (JsonRpc.InvalidMessageException exception) {
                writeJson(exchange, 400, JSONRPCResponse.error(exception.id(),
                        new JSONRPCResponse.JSONRPCError(ErrorCodes.INVALID_REQUEST, "Invalid JSON-RPC message.")));
                return;
            } catch (IOException exception) {
                writeJson(exchange, 400, JSONRPCResponse.error(null,
                        new JSONRPCResponse.JSONRPCError(ErrorCodes.PARSE_ERROR, "Parse error.")));
                return;
            }

            String mismatch = message instanceof JSONRPCRequest request
                    ? validateRequestHeaders(exchange.getRequestHeaders(), request.method(), request.params())
                    : message instanceof JSONRPCNotification notification
                    ? validateRequestHeaders(exchange.getRequestHeaders(), notification.method(), notification.params())
                    : "The endpoint accepts JSON-RPC requests and notifications only.";
            if (mismatch != null) {
                if (message instanceof JSONRPCRequest request) {
                    writeJson(exchange, 400, JSONRPCResponse.error(request.id(),
                            new JSONRPCResponse.JSONRPCError(ErrorCodes.HEADER_MISMATCH, mismatch)));
                } else {
                    sendText(exchange, 400, mismatch);
                }
                return;
            }

            McpTransportContext transportContext = McpTransportContext.create(Map.of(
                    McpHeaders.TRANSPORT_CONTEXT_KEY, McpHeaders.NOT_MIRRORED,
                    RobotMcpRepositories.AUTH_CONTEXT_KEY, principal
            ));

            if (message instanceof JSONRPCNotification notification) {
                mcpServer.handleNotification(transportContext, notification)
                        .block(Duration.ofMillis(DISPATCH_TIMEOUT_MILLIS));
                exchange.sendResponseHeaders(202, -1);
                return;
            }

            JSONRPCRequest request = (JSONRPCRequest) message;
            McpTransportResponse response = mcpServer.handleBlocking(transportContext, request)
                    .block(Duration.ofMillis(DISPATCH_TIMEOUT_MILLIS));
            if (response == null) {
                sendText(exchange, 504, "MCP request timed out.");
            } else if (response instanceof McpTransportResponse.Result result) {
                writeJson(exchange, 200, result.response());
            } else if (response instanceof McpTransportResponse.Error error) {
                writeJson(exchange, statusFor(error.response()), error.response());
            } else if (response instanceof McpTransportResponse.Streaming streaming) {
                writeEventStream(exchange, streaming);
            } else {
                sendText(exchange, 500, "Unsupported MCP response.");
            }
        } catch (Throwable throwable) {
            if (isTimeout(throwable)) {
                sendTextQuietly(exchange, 504, "MCP request timed out.");
            } else {
                ProgrammableRobot.LOGGER.warn("[RobOS MCP] HTTP request failed: {}",
                        throwable.getClass().getSimpleName());
                sendTextQuietly(exchange, 500, "RobOS MCP could not complete the request.");
            }
        } finally {
            deadline.cancel(false);
            if (acquired) inFlight.release();
            exchange.close();
        }
    }

    private static String validateRequestHeaders(Headers headers, String method, Object rawParams) {
        String methodHeader = singleHeader(headers, "Mcp-Method");
        if (methodHeader == null || !methodHeader.equals(method)) {
            return "Mcp-Method must match the JSON-RPC method.";
        }

        String versionHeader = singleHeader(headers, "MCP-Protocol-Version");
        Map<?, ?> params = rawParams instanceof Map<?, ?> map ? map : Map.of();
        Object rawMeta = params.get("_meta");
        Map<?, ?> meta = rawMeta instanceof Map<?, ?> map ? map : Map.of();
        Object rawVersion = meta.get(McpSchema.MetaKeys.PROTOCOL_VERSION);
        if (!(rawVersion instanceof String version)
                || !McpSchema.LATEST_PROTOCOL_VERSION.equals(version)
                || !version.equals(versionHeader)) {
            return "MCP-Protocol-Version must match the supported protocol version in request _meta.";
        }

        String primitiveName = null;
        if ("tools/call".equals(method) || "prompts/get".equals(method)) {
            Object name = params.get("name");
            if (name instanceof String value) primitiveName = value;
        } else if ("resources/read".equals(method)) {
            Object uri = params.get("uri");
            if (uri instanceof String value) primitiveName = value;
        }

        if (primitiveName != null) {
            if (!primitiveName.equals(singleHeader(headers, "Mcp-Name"))) {
                return "Mcp-Name must match the request primitive name or URI.";
            }
        } else if ("tools/call".equals(method) || "prompts/get".equals(method)
                || "resources/read".equals(method)) {
            return "Mcp-Name is required for the requested primitive.";
        }
        return null;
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

    private void writeJson(HttpExchange exchange, int status, Object value) throws IOException {
        byte[] bytes = jsonMapper.writeValueAsString(value).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_RESPONSE_BYTES) {
            sendText(exchange, 413, "MCP response exceeds 512 KiB.");
            return;
        }
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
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
                    throw new IllegalStateException("MCP event stream write failed.", exception);
                }
            }).blockLast(Duration.ofMillis(DISPATCH_TIMEOUT_MILLIS));
        } catch (RuntimeException exception) {
            ProgrammableRobot.LOGGER.debug("[RobOS MCP] SSE response ended early: {}",
                    exception.getClass().getSimpleName());
        }
    }

    private static boolean isTimeout(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof java.util.concurrent.TimeoutException) return true;
            current = current.getCause();
        }
        return false;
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
        byte[] bytes = message.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private static void sendTextQuietly(HttpExchange exchange, int status, String message) {
        try {
            sendText(exchange, status, message);
        } catch (IOException | RuntimeException ignored) {
            // A client may have disconnected or the response may already be committed.
        }
    }

    @Override
    public synchronized void close() {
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
        httpExecutor.shutdownNow();
    }
}
