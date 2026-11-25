package vn.garage.identity.infrastructure;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Limits failed login attempts per (clientIp, normalizedUsername) window.
 * Default policy: 5 failed attempts per 5 minutes (300s), configurable via properties.
 */
@Component
public class LoginRateLimiter {
    private static final int MAX_BUCKETS = 4096;
    private final ConcurrentHashMap<String, ArrayDeque<Long>> failures = new ConcurrentHashMap<>();
    private final Object bucketAdmissionLock = new Object();
    private final Set<String> trustedProxies;
    private final Clock clock;
    private final int maxFailures;
    private final long windowMillis;

    @Autowired
    public LoginRateLimiter(Environment environment, Clock clock) {
        this(parseProxies(environment.getProperty("garage.identity.trusted-proxies",
                        environment.getProperty("garage.public.trusted-proxies", ""))),
                clock,
                Integer.parseInt(environment.getProperty("garage.identity.login-rate-limit.max-failures", "5")),
                Long.parseLong(environment.getProperty("garage.identity.login-rate-limit.window-seconds", "300")) * 1000L);
    }

    public LoginRateLimiter(Set<String> trustedProxies, Clock clock, int maxFailures, long windowMillis) {
        this.trustedProxies = Set.copyOf(trustedProxies);
        this.clock = clock;
        this.maxFailures = Math.max(1, maxFailures);
        this.windowMillis = Math.max(1000L, windowMillis);
    }

    public void checkAllowed(HttpServletRequest request, String username) {
        String key = key(request, username);
        ArrayDeque<Long> queue = failures.get(key);
        if (queue == null) return;
        long now = clock.millis();
        synchronized (queue) {
            prune(queue, now);
            if (queue.size() >= maxFailures) {
                long retryAfter = Math.max(1L, (queue.peekFirst() + windowMillis - now + 999L) / 1000L);
                throw new LoginRateLimitedException(retryAfter);
            }
        }
    }

    public void recordFailure(HttpServletRequest request, String username) {
        String key = key(request, username);
        long now = clock.millis();
        ArrayDeque<Long> queue = failures.get(key);
        if (queue == null) {
            synchronized (bucketAdmissionLock) {
                queue = failures.get(key);
                if (queue == null) {
                    if (failures.size() >= MAX_BUCKETS) {
                        failures.entrySet().removeIf(entry -> {
                            ArrayDeque<Long> q = entry.getValue();
                            synchronized (q) {
                                prune(q, now);
                                return q.isEmpty();
                            }
                        });
                    }
                    if (failures.size() >= MAX_BUCKETS) return;
                    queue = new ArrayDeque<>();
                    failures.put(key, queue);
                }
            }
        }
        synchronized (queue) {
            prune(queue, now);
            queue.addLast(now);
        }
    }

    public void clearFailures(HttpServletRequest request, String username) {
        failures.remove(key(request, username));
    }

    String clientIp(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        if (!trustedProxies.contains(remote)) return remote;
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null) {
            String trimmed = realIp.trim();
            if (trimmed.matches("[0-9a-fA-F:.]{2,45}")) return trimmed;
        }
        return remote;
    }

    private String key(HttpServletRequest request, String username) {
        String normalizedUser = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
        return clientIp(request) + "|" + normalizedUser;
    }

    private void prune(ArrayDeque<Long> queue, long now) {
        while (!queue.isEmpty() && now - queue.peekFirst() >= windowMillis) {
            queue.removeFirst();
        }
    }

    private static Set<String> parseProxies(String raw) {
        if (raw == null || raw.isBlank()) return Set.of();
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    public static final class LoginRateLimitedException extends RuntimeException {
        private final long retryAfterSeconds;

        public LoginRateLimitedException(long retryAfterSeconds) {
            super("LOGIN_RATE_LIMITED");
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public long retryAfterSeconds() {
            return retryAfterSeconds;
        }
    }
}
