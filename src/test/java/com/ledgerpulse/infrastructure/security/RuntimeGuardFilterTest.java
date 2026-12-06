package com.ledgerpulse.infrastructure.security;

import com.ledgerpulse.infrastructure.config.LedgerPulseProperties;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class RuntimeGuardFilterTest {

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-12-05T15:00:00Z"), ZoneOffset.UTC);

    @Test
    void setsSecurityHeadersAndEnforcesConstantTimeApiKey() throws Exception {
        RuntimeGuardFilter filter = new RuntimeGuardFilter(properties("secret-prod-key", 10), fixedClock);
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletRequest unauthorizedReq = new MockHttpServletRequest("GET", "/api/v1/batches");
        MockHttpServletResponse unauthorizedRes = new MockHttpServletResponse();
        filter.doFilter(unauthorizedReq, unauthorizedRes, chain);

        assertThat(unauthorizedRes.getStatus()).isEqualTo(401);
        assertThat(unauthorizedRes.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(unauthorizedRes.getHeader("X-Frame-Options")).isEqualTo("DENY");
        verify(chain, never()).doFilter(unauthorizedReq, unauthorizedRes);

        MockHttpServletRequest authorizedReq = new MockHttpServletRequest("GET", "/api/v1/batches");
        authorizedReq.addHeader("X-Api-Key", "secret-prod-key");
        MockHttpServletResponse authorizedRes = new MockHttpServletResponse();
        filter.doFilter(authorizedReq, authorizedRes, chain);

        assertThat(authorizedRes.getStatus()).isEqualTo(200);
        verify(chain, times(1)).doFilter(authorizedReq, authorizedRes);

        MockHttpServletRequest doubleSlashReq = new MockHttpServletRequest("GET", "//api/v1/batches");
        MockHttpServletResponse doubleSlashRes = new MockHttpServletResponse();
        filter.doFilter(doubleSlashReq, doubleSlashRes, chain);
        assertThat(doubleSlashRes.getStatus()).isEqualTo(401);

        MockHttpServletRequest traversalReq = new MockHttpServletRequest("GET", "/api/v1/local-storage/../batches");
        MockHttpServletResponse traversalRes = new MockHttpServletResponse();
        filter.doFilter(traversalReq, traversalRes, chain);
        assertThat(traversalRes.getStatus()).isEqualTo(401);
    }

    @Test
    void enforcesPerMinuteRateLimitAndExemptsActuator() throws Exception {
        RuntimeGuardFilter filter = new RuntimeGuardFilter(properties("", 2), fixedClock);
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/batches");
            req.setRemoteAddr("10.0.0.5");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, chain);
            assertThat(res.getStatus()).isEqualTo(200);
        }

        MockHttpServletRequest blockedReq = new MockHttpServletRequest("GET", "/api/v1/batches");
        blockedReq.setRemoteAddr("10.0.0.5");
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();
        filter.doFilter(blockedReq, blockedRes, chain);

        assertThat(blockedRes.getStatus()).isEqualTo(429);
        assertThat(blockedRes.getHeader("Retry-After")).isEqualTo("60");

        MockHttpServletRequest actuatorReq = new MockHttpServletRequest("GET", "/actuator/health");
        actuatorReq.setRemoteAddr("10.0.0.5");
        MockHttpServletResponse actuatorRes = new MockHttpServletResponse();
        filter.doFilter(actuatorReq, actuatorRes, chain);

        assertThat(actuatorRes.getStatus()).isEqualTo(200);
    }

    private LedgerPulseProperties properties(String apiKey, int rateLimitPerMin) {
        return new LedgerPulseProperties(
                new LedgerPulseProperties.Aws(
                        "local-memory",
                        "us-east-1",
                        "",
                        "",
                        "",
                        new LedgerPulseProperties.S3("in", "out", 15),
                        new LedgerPulseProperties.Sqs("q", "dlq", false, 1000, 5, 60, 3)
                ),
                new LedgerPulseProperties.Security(apiKey, rateLimitPerMin),
                new LedgerPulseProperties.Demo(true)
        );
    }
}
