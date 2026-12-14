package com.swaggeraiagent.governance.application;

import static com.swaggeraiagent.support.Fixtures.GET_ORDERS;
import static com.swaggeraiagent.support.Fixtures.ORDER_SERVICE;
import static com.swaggeraiagent.support.Fixtures.alice;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swaggeraiagent.governance.api.AuditEvent;
import com.swaggeraiagent.shared.domain.Caller;
import com.swaggeraiagent.shared.domain.RiskLevel;
import com.swaggeraiagent.shared.domain.ServiceId;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import com.swaggeraiagent.support.Fixtures;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class GovernanceTest {

    private final GovernanceProperties properties = new GovernanceProperties(RiskLevel.READ_ONLY, "agent-user",
            Map.of("payments", "payments-reader"), 2, 3);
    private final DefaultPolicyDecisionPoint policy = new DefaultPolicyDecisionPoint(properties);

    @Test
    void allowsAuthorizedReadOnlyCalls() {
        assertThat(policy.decideExecution(alice(), GET_ORDERS, "order-management", RiskLevel.READ_ONLY).allowed())
                .isTrue();
    }

    @Test
    void deniesWritesAboveTheCeilingAndRestrictedOperations() {
        assertThat(policy.decideExecution(alice(), GET_ORDERS, "order-management", RiskLevel.LOW_RISK_WRITE))
                .satisfies(d -> {
                    assertThat(d.allowed()).isFalse();
                    assertThat(d.reason()).contains("exceeds");
                });
        GovernanceProperties permissive = new GovernanceProperties(RiskLevel.RESTRICTED, "agent-user", Map.of(), 1, 1);
        assertThat(new DefaultPolicyDecisionPoint(permissive)
                .decideExecution(alice(), GET_ORDERS, "x", RiskLevel.RESTRICTED).allowed()).isFalse();
    }

    @Test
    void requiresTheDomainRole() {
        assertThat(policy.canAccessDomain(alice(), "payments")).isFalse();
        assertThat(policy.decideExecution(alice(), GET_ORDERS, "payments", RiskLevel.READ_ONLY).allowed()).isFalse();
        Caller reader = new Caller("carol", "acme", Set.of("payments-reader"), "t");
        assertThat(policy.canAccessDomain(reader, "payments")).isTrue();
        assertThat(properties.requiredRoleFor("anything")).isEqualTo("agent-user");
    }

    @Test
    void enforcesPerUserAndPerServiceQuotasInASlidingWindow() {
        MutableClock clock = new MutableClock(Fixtures.NOW);
        SlidingWindowQuotaGuard quotas = new SlidingWindowQuotaGuard(properties, clock);
        Caller bob = new Caller("bob", "acme", Set.of("agent-user"), "t");

        quotas.acquire(alice(), ORDER_SERVICE);
        quotas.acquire(alice(), ORDER_SERVICE);
        assertThatThrownBy(() -> quotas.acquire(alice(), ORDER_SERVICE))
                .extracting(e -> ((PlatformException) e).code()).isEqualTo(ErrorCode.QUOTA_EXCEEDED);

        quotas.acquire(bob, ORDER_SERVICE);
        assertThatThrownBy(() -> quotas.acquire(bob, ORDER_SERVICE)).hasMessageContaining("order-service");
        assertThatCode(() -> quotas.acquire(bob, ServiceId.of("other-service"))).doesNotThrowAnyException();

        clock.advance(Duration.ofSeconds(61));
        assertThatCode(() -> quotas.acquire(alice(), ORDER_SERVICE)).doesNotThrowAnyException();
    }

    @Test
    void auditEnrichesEventsWithTheCurrentCorrelationId() {
        List<AuditEvent> stored = new ArrayList<>();
        AuditService audit = new AuditService((id, at, event) -> stored.add(event), Fixtures.clock());
        MDC.put(AuditService.CORRELATION_ID, "corr-abc");
        try {
            audit.record(AuditEvent.admin("SERVICE_REGISTERED", "admin", Map.of("serviceId", "x")));
            audit.record(AuditEvent.system("X", "SUCCESS", null));
        } finally {
            MDC.remove(AuditService.CORRELATION_ID);
        }
        assertThat(stored).extracting(AuditEvent::correlationId).containsExactly("corr-abc", "corr-abc");
        assertThat(stored.get(1).detail()).isEmpty();
    }

    @Test
    void rejectsInvalidQuotaConfiguration() {
        assertThatThrownBy(() -> new GovernanceProperties(RiskLevel.READ_ONLY, "r", null, 0, 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
