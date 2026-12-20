package dev.silverwall.programmablerobot.mcp;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/** Pure Streamable HTTP boundary checks, kept separate for deterministic unit tests. */
final class RobotMcpHttpSecurity {
    private RobotMcpHttpSecurity() {}

    static boolean validHost(String host, int port) {
        if (host == null) return false;
        String value = host.strip().toLowerCase(Locale.ROOT);
        return value.equals("127.0.0.1:" + port) || value.equals("localhost:" + port);
    }

    /** Non-browser MCP clients omit Origin; browser origins must match the local endpoint exactly. */
    static boolean validOrigin(String origin, int port) {
        if (origin == null) return true;
        try {
            URI value = new URI(origin.strip());
            if (!"http".equalsIgnoreCase(value.getScheme())) return false;
            if (value.getRawUserInfo() != null || value.getRawQuery() != null
                    || value.getRawFragment() != null
                    || (value.getRawPath() != null && !value.getRawPath().isEmpty())) return false;
            if (value.getPort() != port) return false;
            String host = value.getHost();
            return host != null && (host.equalsIgnoreCase("127.0.0.1")
                    || host.equalsIgnoreCase("localhost"));
        } catch (URISyntaxException exception) {
            return false;
        }
    }

    static boolean acceptsRequiredMediaTypes(String accept) {
        if (accept == null) return false;
        boolean json = false;
        boolean events = false;
        for (String part : accept.split(",")) {
            String mediaType = part.split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
            if (mediaType.equals("application/json")) json = true;
            if (mediaType.equals("text/event-stream")) events = true;
        }
        return json && events;
    }

    static String bearer(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) return null;
        String value = authorization.substring(7).strip();
        return value.length() >= 32 && value.length() <= 256 ? value : null;
    }
}
