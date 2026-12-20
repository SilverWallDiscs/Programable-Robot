package dev.silverwall.programmablerobot.mcp.companion;

import io.modelcontextprotocol.modern.McpSchema.Implementation;
import io.modelcontextprotocol.modern.server.McpServer;
import io.modelcontextprotocol.modern.server.transport.HttpServletMcpTransport;
import io.modelcontextprotocol.modern.server.transport.StdioMcpTransport;
import io.modelcontextprotocol.modern.server.feature.PromptsFeature;
import io.modelcontextprotocol.modern.server.feature.ResourcesFeature;
import io.modelcontextprotocol.modern.server.feature.ToolsFeature;
import io.modelcontextprotocol.server.transport.DefaultServerTransportSecurityValidator;
import org.eclipse.jetty.ee11.servlet.FilterHolder;
import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.ee11.servlet.ServletHolder;
import org.eclipse.jetty.server.HttpConfiguration;
import org.eclipse.jetty.server.HttpConnectionFactory;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.server.SecureRequestCustomizer;
import org.eclipse.jetty.server.SslConnectionFactory;
import org.eclipse.jetty.util.ssl.SslContextFactory;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Standalone MCP server. Keep this process out of the Fabric classloader and tick thread. */
public final class RobOSMcpCompanion {
    private RobOSMcpCompanion() { }

    public static void main(String[] args) throws Exception {
        Options options = Options.parse(args);
        String bridgeSecret = BridgeClient.readSecret(options.bridgeSecretFile());
        String stdioToken = System.getenv("ROBOS_MCP_ACCESS_TOKEN");
        BridgeClient bridge = new BridgeClient(options.bridgePort(), bridgeSecret, Duration.ofSeconds(5));
        RobOSMcpRepositories repositories = new RobOSMcpRepositories(bridge, stdioToken);
        McpServer server = McpServer.builder()
                .serverInfo(Implementation.builder("robos-mcp-companion", "3.8.0")
                        .title("RobOS MCP Companion")
                        .description("Scoped, authenticated access to Programmable Robot.")
                        .build())
                .instructions("""
                        Access only robots explicitly allowlisted to the supplied MCP token.
                        All reads and actions are checked again by the Minecraft server, including its Security Lock.
                        Prefer read-only tools. Workflow runs and stops require explicit server opt-in, a matching token scope,
                        confirm=true and a human-readable reason. Never request arbitrary Python or shell execution.
                        """)
                .feature(ToolsFeature.ofSync(repositories.tools()))
                .feature(ResourcesFeature.ofSync(repositories.resources()))
                .feature(PromptsFeature.ofSync(repositories.prompts()))
                .build();

        if (options.http()) {
            runHttp(server, bridge, options);
        } else {
            if (stdioToken == null || stdioToken.isBlank()) {
                throw new SecurityException("STDIO mode requires ROBOS_MCP_ACCESS_TOKEN in the environment.");
            }
            Map<String, Object> authentication = bridge.authenticate(stdioToken);
            System.err.println("RobOS MCP authenticated as " + authentication.get("principal")
                    + "; starting STDIO transport.");
            new StdioMcpTransport(server,
                    io.modelcontextprotocol.json.McpJsonDefaults.getMapper(), System.in, System.out, 64 * 1024)
                    .start().block();
        }
    }

    private static void runHttp(McpServer mcpServer, BridgeClient bridge, Options options) throws Exception {
        boolean loopback = isLoopback(options.bindHost());
        if (!loopback && (options.keystore() == null || options.keystorePassword() == null
                || options.keystorePassword().isBlank())) {
            throw new SecurityException("Non-loopback HTTP binding requires --keystore and ROBOS_MCP_KEYSTORE_PASSWORD (TLS).");
        }
        if (!loopback && (options.allowedHost() == null || options.allowedHost().isBlank())) {
            throw new SecurityException("Non-loopback HTTP binding requires --allowed-host.");
        }

        String publicHost = options.allowedHost() == null || options.allowedHost().isBlank()
                ? options.bindHost() + ":" + options.port() : options.allowedHost();
        DefaultServerTransportSecurityValidator.Builder validator = DefaultServerTransportSecurityValidator.builder()
                .allowedHost(publicHost);
        for (String origin : options.allowedOrigins()) validator.allowedOrigin(origin);

        HttpServletMcpTransport transport = HttpServletMcpTransport.builder(mcpServer)
                .endpoint("/mcp")
                .maxRequestSize(64 * 1024)
                .contextExtractor(request -> io.modelcontextprotocol.common.McpTransportContext.create(
                        Map.of(RobOSMcpRepositories.AUTH_CONTEXT_KEY, safeAuthorization(request.getHeader("Authorization")))))
                .httpHeaderValidator(validator.build())
                .build();

        Server server = new Server();
        ServerConnector connector;
        if (options.keystore() != null) {
            SslContextFactory.Server ssl = new SslContextFactory.Server();
            ssl.setKeyStorePath(options.keystore().toAbsolutePath().toString());
            ssl.setKeyStorePassword(options.keystorePassword());
            HttpConfiguration secure = new HttpConfiguration();
            secure.addCustomizer(new SecureRequestCustomizer());
            connector = new ServerConnector(server,
                    new SslConnectionFactory(ssl, "http/1.1"),
                    new HttpConnectionFactory(secure));
        } else {
            connector = new ServerConnector(server);
        }
        connector.setHost(options.bindHost());
        connector.setPort(options.port());
        connector.setIdleTimeout(30_000L);
        server.addConnector(connector);

        ServletContextHandler context = new ServletContextHandler();
        context.setContextPath("/");
        context.addFilter(new FilterHolder(new BearerAuthenticationFilter(bridge)), "/mcp",
                EnumSet.of(DispatcherType.REQUEST));
        context.addServlet(new ServletHolder(transport), "/mcp");
        server.setHandler(context);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { transport.closeGracefully(); } catch (RuntimeException ignored) { }
            try { server.stop(); } catch (Exception ignored) { }
        }, "RobOS-MCP-Shutdown"));

        server.start();
        System.err.println("RobOS MCP Streamable HTTP listening at "
                + (options.keystore() == null ? "http://" : "https://")
                + publicHost + "/mcp");
        server.join();
    }

    private static String safeAuthorization(String value) {
        return value == null ? "" : value.substring(0, Math.min(value.length(), 300));
    }

    private static boolean isLoopback(String host) {
        return host.equalsIgnoreCase("127.0.0.1") || host.equalsIgnoreCase("localhost")
                || host.equals("::1");
    }

    private static final class BearerAuthenticationFilter implements Filter {
        private final BridgeClient bridge;

        private BearerAuthenticationFilter(BridgeClient bridge) {
            this.bridge = bridge;
        }

        @Override
        public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
                throws IOException, ServletException {
            HttpServletRequest httpRequest = (HttpServletRequest) request;
            HttpServletResponse httpResponse = (HttpServletResponse) response;
            String header = httpRequest.getHeader("Authorization");
            if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
                httpResponse.setHeader("WWW-Authenticate", "Bearer");
                httpResponse.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Bearer token required.");
                return;
            }
            try {
                String token = header.substring(7).strip();
                Map<String, Object> auth = bridge.authenticate(token);
                if (!Boolean.TRUE.equals(auth.get("ok"))) {
                    httpResponse.sendError(HttpServletResponse.SC_UNAUTHORIZED, "RobOS MCP authentication failed.");
                    return;
                }
                chain.doFilter(request, response);
            } catch (SecurityException exception) {
                httpResponse.setHeader("WWW-Authenticate", "Bearer");
                httpResponse.sendError(HttpServletResponse.SC_UNAUTHORIZED, exception.getMessage());
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                httpResponse.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Authentication interrupted.");
            }
        }
    }

    private record Options(boolean http, String bindHost, int port, int bridgePort,
                           Path bridgeSecretFile, Path keystore, String keystorePassword,
                           String allowedHost, List<String> allowedOrigins) {
        static Options parse(String[] args) {
            boolean http = false;
            String bind = "127.0.0.1";
            int port = 39372;
            int bridgePort = 39371;
            Path secretFile = Path.of(System.getProperty("user.home"), ".minecraft", "config",
                    "programmable_robot", "mcp", "bridge.secret");
            Path keystore = null;
            String keystorePassword = System.getenv("ROBOS_MCP_KEYSTORE_PASSWORD");
            String allowedHost = null;
            java.util.ArrayList<String> allowedOrigins = new java.util.ArrayList<>();
            for (int index = 0; index < args.length; index++) {
                String arg = args[index];
                switch (arg) {
                    case "--http" -> http = true;
                    case "--bind" -> bind = next(args, ++index, arg);
                    case "--port" -> port = parsePort(next(args, ++index, arg), arg);
                    case "--bridge-port" -> bridgePort = parsePort(next(args, ++index, arg), arg);
                    case "--bridge-secret-file" -> secretFile = Path.of(next(args, ++index, arg));
                    case "--keystore" -> keystore = Path.of(next(args, ++index, arg));
                    case "--allowed-host" -> allowedHost = next(args, ++index, arg);
                    case "--allowed-origin" -> allowedOrigins.add(next(args, ++index, arg));
                    case "--help" -> {
                        System.err.println("""
                                RobOS MCP Companion:
                                  (default) STDIO MCP transport
                                  --http                         start Streamable HTTP transport
                                  --bind <host>                  default 127.0.0.1
                                  --port <port>                  default 39372
                                  --bridge-port <port>           default 39371
                                  --bridge-secret-file <path>    Fabric config secret
                                  --keystore <path>              required for non-loopback HTTPS
                                  --allowed-host <host:port>     required for non-loopback
                                  --allowed-origin <origin>      optional explicit browser Origin
                                STDIO requires ROBOS_MCP_ACCESS_TOKEN.
                                TLS key password comes from ROBOS_MCP_KEYSTORE_PASSWORD.
                                """);
                        System.exit(0);
                    }
                    default -> throw new IllegalArgumentException("Unknown argument: " + arg);
                }
            }
            return new Options(http, bind, port, bridgePort, secretFile, keystore, keystorePassword,
                    allowedHost, List.copyOf(allowedOrigins));
        }

        private static String next(String[] args, int index, String option) {
            if (index >= args.length || args[index].isBlank()) {
                throw new IllegalArgumentException("Missing value for " + option);
            }
            return args[index];
        }

        private static int parsePort(String value, String option) {
            try {
                int port = Integer.parseInt(value);
                if (port < 1024 || port > 65535) throw new NumberFormatException();
                return port;
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException(option + " must be a port between 1024 and 65535.");
            }
        }
    }
}
