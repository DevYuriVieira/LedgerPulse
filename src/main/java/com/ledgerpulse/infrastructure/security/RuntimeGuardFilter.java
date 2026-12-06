package com.ledgerpulse.infrastructure.security;

import com.ledgerpulse.infrastructure.config.LedgerPulseProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class RuntimeGuardFilter extends OncePerRequestFilter {

    private static final int MAX_TRACKED_CLIENTS = 4096;

    private final LedgerPulseProperties properties;
    private final Clock clock;
    private final ConcurrentHashMap<String, WindowBucket> buckets = new ConcurrentHashMap<>();

    public RuntimeGuardFilter(LedgerPulseProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");

        String rawPath = request.getRequestURI() == null ? "" : request.getRequestURI();
        String path = rawPath.replaceAll("/{2,}", "/");
        boolean isLocalStorage = path.startsWith("/api/v1/local-storage/") && !rawPath.contains("..");
        if (!path.startsWith("/api/v1/") || isLocalStorage) {
            filterChain.doFilter(request, response);
            return;
        }

        if (!isAuthorized(request)) {
            writeProblem(response, HttpStatus.UNAUTHORIZED, "Unauthorized", "Missing or invalid X-Api-Key header");
            return;
        }

        if (!tryConsumeRateLimit(request)) {
            response.setHeader("Retry-After", "60");
            writeProblem(response, HttpStatus.TOO_MANY_REQUESTS, "Too Many Requests", "Rate limit exceeded");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean isAuthorized(HttpServletRequest request) {
        LedgerPulseProperties.Security security = properties.security();
        if (security == null || security.apiKey() == null || security.apiKey().isBlank()) {
            return true;
        }
        String provided = request.getHeader("X-Api-Key");
        if (provided == null || provided.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                security.apiKey().getBytes(StandardCharsets.UTF_8),
                provided.getBytes(StandardCharsets.UTF_8)
        );
    }

    private boolean tryConsumeRateLimit(HttpServletRequest request) {
        LedgerPulseProperties.Security security = properties.security();
        int limit = (security != null && security.rateLimitPerMinute() > 0)
                ? security.rateLimitPerMinute()
                : 240;

        long currentMinute = clock.millis() / 60_000L;
        if (buckets.size() > MAX_TRACKED_CLIENTS) {
            buckets.entrySet().removeIf(entry -> entry.getValue().minuteEpoch() < currentMinute);
        }

        String clientKey = request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
        WindowBucket bucket = buckets.compute(clientKey, (key, existing) -> {
            if (existing == null || existing.minuteEpoch() != currentMinute) {
                return new WindowBucket(currentMinute, new AtomicInteger(1));
            }
            existing.counter().incrementAndGet();
            return existing;
        });
        return bucket.counter().get() <= limit;
    }

    private void writeProblem(HttpServletResponse response, HttpStatus status, String title, String detail) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String body = """
                {"title":"%s","status":%d,"detail":"%s"}""".formatted(title, status.value(), detail);
        response.getWriter().write(body);
    }

    private record WindowBucket(long minuteEpoch, AtomicInteger counter) {
    }
}
