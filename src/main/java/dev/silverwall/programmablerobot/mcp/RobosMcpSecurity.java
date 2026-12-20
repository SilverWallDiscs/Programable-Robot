package dev.silverwall.programmablerobot.mcp;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/** Small, deterministic security checks shared by the HTTP transport and tests. */
final class RobosMcpSecurity {
    private RobosMcpSecurity() {}

    static boolean isAllowedHost(String hostHeader, int port) {
        if (hostHeader == null) return false;
        String normalized = hostHeader.strip().toLowerCase(Locale.ROOT);
        return normalized.equals("127.0.0.1:" + port) || normalized.equals("localhost:" + port);
    }

    static boolean isAllowedOrigin(String originHeader, int port) {
        if (originHeader == null) return true;
        try {
            URI origin = new URI(originHeader.strip());
            if (!"http".equalsIgnoreCase(origin.getScheme())) return false;
            if (origin.getRawUserInfo() != null || origin.getRawPath() != null && !origin.getRawPath().isEmpty()) {
                return false;
            }
            if (origin.getRawQuery() != null || origin.getRawFragment() != null || origin.getPort() != port) {
                return false;
            }
            String host = origin.getHost();
            return host != null && (host.equalsIgnoreCase("127.0.0.1") || host.equalsIgnoreCase("localhost"));
        } catch (URISyntaxException exception) {
            return false;
        }
    }

    static boolean hasRequiredAcceptTypes(String acceptHeader) {
        if (acceptHeader == null) return false;
        boolean json = false;
        boolean eventStream = false;
        for (String entry : acceptHeader.split(",")) {
            String mediaType = entry.split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
            if (mediaType.equals("application/json")) json = true;
            if (mediaType.equals("text/event-stream")) eventStream = true;
        }
        return json && eventStream;
    }

    static boolean isBearerTokenValid(String authorizationHeader, byte[] expectedDigest) {
        if (authorizationHeader == null || expectedDigest == null) return false;
        String value = authorizationHeader.strip();
        if (!value.regionMatches(true, 0, "Bearer ", 0, 7)) return false;
        String token = value.substring(7).strip();
        if (token.length() < 40 || token.length() > 128) return false;
        try {
            byte[] receivedDigest = MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8));
            return MessageDigest.isEqual(expectedDigest, receivedDigest);
        } catch (NoSuchAlgorithmException exception) {
            return false;
        }
    }
}
