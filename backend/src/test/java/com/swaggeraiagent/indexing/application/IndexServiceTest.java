package com.swaggeraiagent.indexing.application;

import static com.swaggeraiagent.support.Fixtures.GET_ORDERS;
import static com.swaggeraiagent.support.Fixtures.NOW;
import static com.swaggeraiagent.support.Fixtures.ORDER_SERVICE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swaggeraiagent.indexing.api.IndexHit;
import com.swaggeraiagent.registry.api.ApprovalState;
import com.swaggeraiagent.registry.api.CapabilityRegistry;
import com.swaggeraiagent.registry.api.CapabilityView;
import com.swaggeraiagent.registry.api.IndexChange;
import com.swaggeraiagent.registry.api.Lifecycle;
import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.RiskLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class IndexServiceTest {

    private final CapabilityRegistry registry = mock(CapabilityRegistry.class);
    private final RecordingIndex index = new RecordingIndex();
    private final IndexService service = new IndexService(registry, index, new SemanticDocumentBuilder());

    @Test
    void indexesOnlyActiveApprovedCapabilities() {
        CapabilityId pending = CapabilityId.of(ORDER_SERVICE, "getOrder");
        when(registry.pendingIndexChanges(100)).thenReturn(List.of(new IndexChange(1, GET_ORDERS, 0),
                new IndexChange(2, pending, 0)));
        when(registry.find(GET_ORDERS)).thenReturn(Optional.of(view(GET_ORDERS, ApprovalState.APPROVED)));
        when(registry.find(pending)).thenReturn(Optional.of(view(pending, ApprovalState.PENDING_APPROVAL)));

        assertThat(service.synchronizePending()).isEqualTo(2);

        assertThat(index.upserted).extracting(SemanticDocument::id).containsExactly(GET_ORDERS);
        assertThat(index.deleted).containsExactly(pending);
        verify(registry).markIndexed(1);
        verify(registry).markIndexed(2);
    }

    @Test
    void failedSynchronizationIsRecordedForRetry() {
        when(registry.pendingIndexChanges(100)).thenReturn(List.of(new IndexChange(7, GET_ORDERS, 2)));
        when(registry.find(GET_ORDERS)).thenThrow(new IllegalStateException("qdrant down"));

        assertThat(service.synchronizePending()).isZero();
        verify(registry).markIndexFailed(7, "IllegalStateException: qdrant down");
    }

    @Test
    void rebuildClearsAndReindexesFromTheRegistry() {
        when(registry.listIndexable()).thenReturn(List.of(view(GET_ORDERS, ApprovalState.APPROVED),
                view(CapabilityId.of(ORDER_SERVICE, "getOrder"), ApprovalState.REJECTED)));

        assertThat(service.rebuild()).isEqualTo(1);
        assertThat(index.cleared).isTrue();
    }

    @Test
    void searchRequiresAQueryAndDomains() {
        assertThat(service.search(" ", Set.of("order-management"), 5)).isEmpty();
        assertThat(service.search("orders", Set.of(), 5)).isEmpty();
        service.search("orders", Set.of("order-management"), 500);
        assertThat(index.lastTopK).isEqualTo(50);
    }

    @Test
    void semanticDocumentsContainMetadataButNoSecrets() {
        CapabilityView capability = new CapabilityView(GET_ORDERS, ORDER_SERVICE, "getCustomerOrders",
                "order-management", Lifecycle.ACTIVE, ApprovalState.APPROVED, 3, 3, RiskLevel.READ_ONLY,
                "Retrieve customer orders", "Use header Authorization: Bearer abcdefghijkl. password=hunter2",
                List.of("orders"), "GET", "/customers/{customerId}/orders", NOW);

        SemanticDocument doc = new SemanticDocumentBuilder().build(capability);

        assertThat(doc.version()).isEqualTo(3);
        assertThat(doc.text()).contains("get customer orders").contains("order management")
                .contains("Resource: customers orders").contains("[redacted]")
                .doesNotContain("abcdefghijkl").doesNotContain("hunter2").doesNotContain("{customerId}");
    }

    private static CapabilityView view(CapabilityId id, ApprovalState state) {
        return new CapabilityView(id, id.serviceId(), id.operationId(), "order-management", Lifecycle.ACTIVE, state,
                1, state == ApprovalState.APPROVED ? 1 : null, RiskLevel.READ_ONLY, "Summary", "", List.of(), "GET",
                "/x", NOW);
    }

    static final class RecordingIndex implements VectorIndexPort {
        final List<SemanticDocument> upserted = new ArrayList<>();
        final List<CapabilityId> deleted = new ArrayList<>();
        boolean cleared;
        int lastTopK;

        @Override
        public void upsert(SemanticDocument document) {
            upserted.add(document);
        }

        @Override
        public void delete(CapabilityId id) {
            deleted.add(id);
        }

        @Override
        public List<IndexHit> search(String query, Set<String> domains, int topK) {
            lastTopK = topK;
            return List.of();
        }

        @Override
        public void clear() {
            cleared = true;
        }
    }

}
