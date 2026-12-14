package com.swaggeraiagent.retrieval.application;

import static com.swaggeraiagent.support.Fixtures.GET_ORDERS;
import static com.swaggeraiagent.support.Fixtures.alice;
import static com.swaggeraiagent.support.Fixtures.executableOrders;
import static com.swaggeraiagent.support.Fixtures.orderServiceDescriptor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swaggeraiagent.discovery.api.ServiceCatalog;
import com.swaggeraiagent.execution.api.ServiceHealth;
import com.swaggeraiagent.governance.api.PolicyDecision;
import com.swaggeraiagent.governance.api.PolicyDecisionPoint;
import com.swaggeraiagent.indexing.api.CapabilityIndex;
import com.swaggeraiagent.indexing.api.IndexHit;
import com.swaggeraiagent.registry.api.CapabilityRegistry;
import com.swaggeraiagent.retrieval.api.RetrievedCapability;
import com.swaggeraiagent.shared.domain.CapabilityRef;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RetrievalServiceTest {

    private final ServiceCatalog catalog = mock(ServiceCatalog.class);
    private final PolicyDecisionPoint policy = mock(PolicyDecisionPoint.class);
    private final CapabilityIndex index = mock(CapabilityIndex.class);
    private final CapabilityRegistry registry = mock(CapabilityRegistry.class);
    private final ServiceHealth health = mock(ServiceHealth.class);
    private final RetrievalService retrieval = new RetrievalService(catalog, policy, index, registry, health);

    @BeforeEach
    void setUp() {
        when(catalog.listEnabled()).thenReturn(List.of(orderServiceDescriptor("http://orders/")));
        when(policy.canAccessDomain(any(), eq("order-management"))).thenReturn(true);
        when(policy.decideExecution(any(), any(), any(), any())).thenReturn(PolicyDecision.allow());
        when(health.isAvailable(any())).thenReturn(true);
        when(index.search(anyString(), any(), anyInt())).thenReturn(List.of(new IndexHit(GET_ORDERS, 1, 4.2)));
        when(registry.findExecutable(any())).thenReturn(List.of(executableOrders()));
    }

    @Test
    void returnsRegistryValidatedCandidatesWithinTheCallersDomains() {
        List<RetrievedCapability> result = retrieval.retrieve(alice(), "customer orders", 5);

        assertThat(result).singleElement().satisfies(r -> {
            assertThat(r.capability().ref()).isEqualTo(new CapabilityRef(GET_ORDERS, 1));
            assertThat(r.score()).isGreaterThan(0.7);
        });
        verify(index).search("customer orders", Set.of("order-management"), 15);
        verify(registry).findExecutable(List.of(new CapabilityRef(GET_ORDERS, 1)));
    }

    @Test
    void excludesCandidatesDeniedByPolicyOrOnUnhealthyServices() {
        when(policy.decideExecution(any(), any(), any(), any())).thenReturn(PolicyDecision.deny("no"));
        assertThat(retrieval.retrieve(alice(), "orders", 5)).isEmpty();

        when(policy.decideExecution(any(), any(), any(), any())).thenReturn(PolicyDecision.allow());
        when(health.isAvailable(any())).thenReturn(false);
        assertThat(retrieval.retrieve(alice(), "orders", 5)).isEmpty();
    }

    @Test
    void staleIndexHitsAreDroppedByTheRegistry() {
        when(registry.findExecutable(any())).thenReturn(List.of());
        assertThat(retrieval.retrieve(alice(), "orders", 5)).isEmpty();
    }

    @Test
    void callersWithoutDomainAccessSearchNothing() {
        when(policy.canAccessDomain(any(), any())).thenReturn(false);
        when(index.search(anyString(), eq(Set.of()), anyInt())).thenReturn(List.of());
        assertThat(retrieval.retrieve(alice(), "orders", 5)).isEmpty();
    }

    @Test
    void rerankingRewardsKeywordOverlap() {
        assertThat(LexicalReranker.overlap("customer orders", "getCustomerOrders Retrieve orders")).isEqualTo(1.0);
        assertThat(LexicalReranker.overlap("weather", "getCustomerOrders")).isZero();
        assertThat(LexicalReranker.overlap("a", "anything")).isZero();
        assertThat(LexicalReranker.combine(1.0, "x", "y")).isEqualTo(LexicalReranker.VECTOR_WEIGHT);
    }
}
