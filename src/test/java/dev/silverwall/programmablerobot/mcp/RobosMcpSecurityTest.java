package dev.silverwall.programmablerobot.mcp;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RobosMcpSecurityTest {
    @Test
    void hostHeaderMustRemainOnTheConfiguredLoopbackPort() {
        assertTrue(RobosMcpSecurity.isAllowedHost("127.0.0.1:8765", 8765));
        assertTrue(RobosMcpSecurity.isAllowedHost("localhost:8765", 8765));
        assertFalse(RobosMcpSecurity.isAllowedHost("localhost.evil.test:8765", 8765));
        assertFalse(RobosMcpSecurity.isAllowedHost("127.0.0.1:8766", 8765));
        assertFalse(RobosMcpSecurity.isAllowedHost("0.0.0.0:8765", 8765));
        assertFalse(RobosMcpSecurity.isAllowedHost(null, 8765));
    }

    @Test
    void originValidationRejectsDnsRebindingAndNonLoopbackOrigins() {
        assertTrue(RobosMcpSecurity.isAllowedOrigin(null, 8765));
        assertTrue(RobosMcpSecurity.isAllowedOrigin("http://127.0.0.1:8765", 8765));
        assertTrue(RobosMcpSecurity.isAllowedOrigin("http://localhost:8765", 8765));
        assertFalse(RobosMcpSecurity.isAllowedOrigin("http://localhost.evil.test:8765", 8765));
        assertFalse(RobosMcpSecurity.isAllowedOrigin("http://127.0.0.1:8766", 8765));
        assertFalse(RobosMcpSecurity.isAllowedOrigin("https://127.0.0.1:8765", 8765));
        assertFalse(RobosMcpSecurity.isAllowedOrigin("null", 8765));
        assertFalse(RobosMcpSecurity.isAllowedOrigin("http://127.0.0.1:8765/evil", 8765));
    }

    @Test
    void acceptHeaderMustOfferJsonAndEventStream() {
        assertTrue(RobosMcpSecurity.hasRequiredAcceptTypes("application/json, text/event-stream"));
        assertTrue(RobosMcpSecurity.hasRequiredAcceptTypes(
                "text/event-stream; charset=utf-8, application/json"));
        assertFalse(RobosMcpSecurity.hasRequiredAcceptTypes("application/json"));
        assertFalse(RobosMcpSecurity.hasRequiredAcceptTypes("*/*"));
        assertFalse(RobosMcpSecurity.hasRequiredAcceptTypes(null));
    }

    @Test
    void bearerTokenIsComparedByDigestAndRejectsInvalidHeaders() throws Exception {
        String token = "0123456789abcdef0123456789abcdef0123456789A";
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.UTF_8));

        assertTrue(RobosMcpSecurity.isBearerTokenValid("Bearer " + token, digest));
        assertTrue(RobosMcpSecurity.isBearerTokenValid("bearer " + token, digest));
        assertFalse(RobosMcpSecurity.isBearerTokenValid("Bearer wrong-token", digest));
        assertFalse(RobosMcpSecurity.isBearerTokenValid(token, digest));
        assertFalse(RobosMcpSecurity.isBearerTokenValid(null, digest));
    }

    @Test
    void fixedWindowRateLimiterRejectsExcessAndResetsOnNextWindow() {
        RobosMcpRequestLimiter limiter = new RobosMcpRequestLimiter(2);
        assertTrue(limiter.tryAcquire(100L));
        assertTrue(limiter.tryAcquire(200L));
        assertFalse(limiter.tryAcquire(300L));
        assertTrue(limiter.tryAcquire(60_000_000_100L));
    }
}
