package com.swaggeraiagent.shared.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import org.junit.jupiter.api.Test;

class IdentifiersTest {

    @Test
    void capabilityIdSplitsIntoServiceAndOperation() {
        CapabilityId id = CapabilityId.of(ServiceId.of("order-service"), "getCustomerOrders");
        assertThat(id.value()).isEqualTo("order-service.getCustomerOrders");
        assertThat(id.serviceId()).isEqualTo(ServiceId.of("order-service"));
        assertThat(id.operationId()).isEqualTo("getCustomerOrders");
        assertThat(id).hasToString("order-service.getCustomerOrders");
    }

    @Test
    void rejectsMalformedIdentifiers() {
        assertThatThrownBy(() -> ServiceId.of("Order Service")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CapabilityId("no-separator")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CapabilityId("svc.bad op")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CapabilityRef(new CapabilityId("svc-a.op"), 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(CapabilityId.isValidOperationId("../etc")).isFalse();
    }

    @Test
    void riskLevelsOrderAndCombine() {
        assertThat(RiskLevel.READ_ONLY.isAtMost(RiskLevel.LOW_RISK_WRITE)).isTrue();
        assertThat(RiskLevel.RESTRICTED.isAtMost(RiskLevel.BUSINESS_CRITICAL_WRITE)).isFalse();
        assertThat(RiskLevel.max(RiskLevel.READ_ONLY, RiskLevel.RESTRICTED)).isEqualTo(RiskLevel.RESTRICTED);
        assertThat(RiskLevel.fromLevel(3)).isEqualTo(RiskLevel.BUSINESS_CRITICAL_WRITE);
        assertThat(new CapabilityRef(new CapabilityId("svc-a.op"), 2)).hasToString("svc-a.op@v2");
    }

    @Test
    void callerNeverPrintsItsToken() {
        Caller caller = new Caller("alice", "acme", Set.of("agent-user"), "secret-token");
        assertThat(caller.toString()).doesNotContain("secret-token");
        assertThat(caller.hasRole("agent-user")).isTrue();
    }
}
