package com.swaggeraiagent.execution.application;

import com.swaggeraiagent.execution.api.ServiceHealth;
import com.swaggeraiagent.shared.domain.ServiceId;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Minimal circuit breaker: after {@code failureThreshold} consecutive transport/5xx failures a service is excluded
 * for {@code openDuration}; the first call afterwards acts as the probe.
 */
@Component
class ServiceHealthTracker implements ServiceHealth {

    private final Map<ServiceId, State> states = new ConcurrentHashMap<>();
    private final ExecutionProperties properties;
    private final Clock clock;

    ServiceHealthTracker(ExecutionProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public boolean isAvailable(ServiceId serviceId) {
        State state = states.get(serviceId);
        return state == null || state.openUntil() == null || !clock.instant().isBefore(state.openUntil());
    }

    void recordSuccess(ServiceId serviceId) {
        states.remove(serviceId);
    }

    void recordFailure(ServiceId serviceId) {
        states.compute(serviceId, (id, previous) -> {
            int failures = previous == null ? 1 : previous.consecutiveFailures() + 1;
            Instant openUntil = failures >= properties.failureThreshold()
                    ? clock.instant().plus(properties.openDuration()) : null;
            return new State(failures, openUntil);
        });
    }

    private record State(int consecutiveFailures, Instant openUntil) {
    }
}
