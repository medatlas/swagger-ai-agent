package com.swaggeraiagent.governance.application;

import com.swaggeraiagent.governance.api.QuotaGuard;
import com.swaggeraiagent.shared.domain.Caller;
import com.swaggeraiagent.shared.domain.ServiceId;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/**
 * Single-node sliding-window quota. A distributed limiter (for example Redis-backed) replaces it when the runtime
 * is scaled horizontally.
 */
@Service
class SlidingWindowQuotaGuard implements QuotaGuard {

    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final Map<String, Deque<Instant>> windows = new ConcurrentHashMap<>();
    private final GovernanceProperties properties;
    private final Clock clock;

    SlidingWindowQuotaGuard(GovernanceProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public void acquire(Caller caller, ServiceId serviceId) {
        Instant now = clock.instant();
        String userKey = "user:" + caller.tenant() + ":" + caller.subject();
        String serviceKey = "service:" + serviceId.value();
        synchronized (this) {
            if (!hasCapacity(userKey, properties.userCallsPerMinute(), now)) {
                throw new PlatformException(ErrorCode.QUOTA_EXCEEDED, "Per-user tool call quota exceeded");
            }
            if (!hasCapacity(serviceKey, properties.serviceCallsPerMinute(), now)) {
                throw new PlatformException(ErrorCode.QUOTA_EXCEEDED, "Quota for service '" + serviceId
                        + "' exceeded");
            }
            windows.get(userKey).addLast(now);
            windows.get(serviceKey).addLast(now);
        }
    }

    private boolean hasCapacity(String key, int limit, Instant now) {
        Deque<Instant> window = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
        Instant cutoff = now.minus(WINDOW);
        while (!window.isEmpty() && !window.peekFirst().isAfter(cutoff)) {
            window.pollFirst();
        }
        return window.size() < limit;
    }
}
