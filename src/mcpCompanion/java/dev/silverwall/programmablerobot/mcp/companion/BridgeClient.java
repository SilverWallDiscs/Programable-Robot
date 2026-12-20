package dev.silverwall.programmablerobot.mcp.companion;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.TypeRef;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

/** Small typed client for the Fabric-side loopback bridge. */
final class BridgeClient {
    private static final int MAX_RESPONSE_BYTES = 512 * 1024;
    private static final McpJsonMapper JSON = McpJsonDefaults.getMapper();

    private final HttpClient client;
    private final URI baseUri;
    private final String bridgeSecret;
    private final Duration timeout;

    BridgeClient(int port, String secret, Duration timeout) {
        if (port < 1024 || port > 65535) throw new IllegalArgumentException("Bridge port must be between 1024 and 65535.");
        if (secret == null || secret.length() < 40 || secret.length() > 128) {
            throw new IllegalArgumentException("Bridge secret is missing or malformed.");
        }
        this.baseUri = URI.create("http://127.0.0.1:" + port + "/bridge/v1/");
        this.bridgeSecret = secret;
        this.timeout = timeout == null ? Duration.ofSeconds(5) : timeout;
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2))
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    static String readSecret(Path path) throws IOException {
        String value = Files.readString(path, StandardCharsets.US_ASCII).strip();
        if (value.length() < 40 || value.length() > 128) {
            throw new IOException("The Fabric bridge.secret file is missing or malformed.");
        }
        return value;
    }

    Map<String, Object> authenticate(String bearerToken) throws IOException, InterruptedException {
        return request("auth", bearerToken, Map.of());
    }

    Map<String, Object> call(String bearerToken, String tool, Map<String, Object> arguments)
            throws IOException, InterruptedException {
        return request("call", bearerToken, Map.of("tool", tool, "arguments",
                arguments == null ? Map.of() : arguments));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> request(String endpoint, String bearerToken, Object body)
            throws IOException, InterruptedException {
        if (bearerToken == null || bearerToken.length() < 32 || bearerToken.length() > 256) {
            throw new SecurityException("Set ROBOS_MCP_ACCESS_TOKEN to a configured MCP access token.");
        }
        byte[] payload = JSON.writeValueAsBytes(body);
        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve(endpoint))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("X-RobOS-Bridge-Secret", bridgeSecret)
                .header("Authorization", "Bearer " + bearerToken)
                .POST(HttpRequest.BodyPublishers.ofByteArray(payload))
                .build();
        HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        byte[] responseBody = response.body();
        if (responseBody.length > MAX_RESPONSE_BYTES) throw new IOException("RobOS bridge response exceeds 512 KiB.");
        String responseText = new String(responseBody, StandardCharsets.UTF_8);
        Map<String, Object> parsed;
        try {
            parsed = JSON.readValue(responseText, new TypeRef<Map<String, Object>>() { });
        } catch (RuntimeException | IOException exception) {
            throw new IOException("RobOS bridge returned invalid JSON.", exception);
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            Object message = parsed.get("error");
            if (response.statusCode() == 401 || response.statusCode() == 403) {
                throw new SecurityException(message == null ? "RobOS MCP access was denied." : message.toString());
            }
            throw new IOException(message == null ? "RobOS bridge request failed with HTTP " + response.statusCode()
                    : message.toString());
        }
        return parsed;
    }
}
