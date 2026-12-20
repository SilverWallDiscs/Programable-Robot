package dev.silverwall.programmablerobot.mcp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RobotMcpHttpSecurityTest {
    @Test
    void hostMustMatchLoopbackAndConfiguredPort() {
        assertTrue(RobotMcpHttpSecurity.validHost("127.0.0.1:39371", 39371));
        assertTrue(RobotMcpHttpSecurity.validHost("localhost:39371", 39371));
        assertFalse(RobotMcpHttpSecurity.validHost("localhost.attacker.invalid:39371", 39371));
        assertFalse(RobotMcpHttpSecurity.validHost("127.0.0.1:39372", 39371));
        assertFalse(RobotMcpHttpSecurity.validHost("0.0.0.0:39371", 39371));
        assertFalse(RobotMcpHttpSecurity.validHost(null, 39371));
    }

    @Test
    void browserOriginMustMatchTheExactLocalEndpoint() {
        assertTrue(RobotMcpHttpSecurity.validOrigin(null, 39371));
        assertTrue(RobotMcpHttpSecurity.validOrigin("http://127.0.0.1:39371", 39371));
        assertTrue(RobotMcpHttpSecurity.validOrigin("http://localhost:39371", 39371));
        assertFalse(RobotMcpHttpSecurity.validOrigin("http://localhost.attacker.invalid:39371", 39371));
        assertFalse(RobotMcpHttpSecurity.validOrigin("http://127.0.0.1:39372", 39371));
        assertFalse(RobotMcpHttpSecurity.validOrigin("https://127.0.0.1:39371", 39371));
        assertFalse(RobotMcpHttpSecurity.validOrigin("http://127.0.0.1:39371/path", 39371));
        assertFalse(RobotMcpHttpSecurity.validOrigin("null", 39371));
    }

    @Test
    void streamableHttpRequiresBothResponseMediaTypes() {
        assertTrue(RobotMcpHttpSecurity.acceptsRequiredMediaTypes("application/json, text/event-stream"));
        assertTrue(RobotMcpHttpSecurity.acceptsRequiredMediaTypes(
                "text/event-stream; charset=utf-8, application/json"));
        assertFalse(RobotMcpHttpSecurity.acceptsRequiredMediaTypes("application/json"));
        assertFalse(RobotMcpHttpSecurity.acceptsRequiredMediaTypes("*/*"));
        assertFalse(RobotMcpHttpSecurity.acceptsRequiredMediaTypes(null));
    }

    @Test
    void bearerHeaderIsParsedStrictly() {
        assertTrue("secret-token-which-is-long-enough-for-mcp".equals(
                RobotMcpHttpSecurity.bearer("Bearer secret-token-which-is-long-enough-for-mcp")));
        assertNull(RobotMcpHttpSecurity.bearer("Basic secret-token-which-is-long-enough-for-mcp"));
        assertNull(RobotMcpHttpSecurity.bearer("Bearer short"));
        assertNull(RobotMcpHttpSecurity.bearer(null));
    }
}
