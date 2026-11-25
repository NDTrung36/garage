package vn.garage.identity.infrastructure;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.*;

class LoginRateLimiterTest {
    @Test
    void blocksAfterFiveFailuresPerIpAndUsernameAndClearsOnSuccess() {
        Clock clock = Clock.fixed(Instant.parse("2026-11-25T10:00:00Z"), ZoneOffset.UTC);
        var limiter = new LoginRateLimiter(Set.of(), clock, 5, 300_000L);
        var req = request("10.0.0.5");

        for (int i = 0; i < 5; i++) {
            limiter.checkAllowed(req, "admin");
            limiter.recordFailure(req, "Admin");
        }
        var blocked = assertThrows(LoginRateLimiter.LoginRateLimitedException.class,
                () -> limiter.checkAllowed(req, "ADMIN"));
        assertTrue(blocked.retryAfterSeconds() > 0 && blocked.retryAfterSeconds() <= 300);

        // Different username from same IP (e.g. another staff member on garage LAN) is not blocked.
        assertDoesNotThrow(() -> limiter.checkAllowed(req, "staff"));

        // Clearing failures (after a successful login) unblocks the key.
        limiter.clearFailures(req, "admin");
        assertDoesNotThrow(() -> limiter.checkAllowed(req, "admin"));
    }

    @Test
    void ignoresSpoofedXForwardedForAndOnlyTrustsXRealIpFromConfiguredProxy() {
        Clock clock = Clock.fixed(Instant.parse("2026-11-25T10:00:00Z"), ZoneOffset.UTC);
        var limiter = new LoginRateLimiter(Set.of("127.0.0.1"), clock, 5, 300_000L);

        var spoofed = request("127.0.0.1");
        spoofed.addHeader("X-Forwarded-For", "1.2.3.4, 5.6.7.8");
        assertEquals("127.0.0.1", limiter.clientIp(spoofed));

        var fromTrusted = request("127.0.0.1");
        fromTrusted.addHeader("X-Real-IP", "203.0.113.9");
        assertEquals("203.0.113.9", limiter.clientIp(fromTrusted));

        var fromUntrusted = request("192.168.1.9");
        fromUntrusted.addHeader("X-Real-IP", "203.0.113.9");
        assertEquals("192.168.1.9", limiter.clientIp(fromUntrusted));
    }

    private static MockHttpServletRequest request(String remoteAddr) {
        var req = new MockHttpServletRequest("POST", "/api/auth/login");
        req.setRemoteAddr(remoteAddr);
        return req;
    }
}
