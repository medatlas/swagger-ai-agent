package com.swaggeraiagent.registry.application;

import static com.swaggeraiagent.support.Fixtures.GET_ORDERS;
import static com.swaggeraiagent.support.Fixtures.ORDER_SERVICE;
import static com.swaggeraiagent.support.Fixtures.operation;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swaggeraiagent.registry.api.ApprovalDecision;
import com.swaggeraiagent.registry.api.ApprovalState;
import com.swaggeraiagent.registry.api.CapabilityQuery;
import com.swaggeraiagent.registry.api.ExecutableCapability;
import com.swaggeraiagent.registry.api.Lifecycle;
import com.swaggeraiagent.registry.api.ReconciliationResult;
import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.CapabilityRef;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import com.swaggeraiagent.support.Fixtures;
import com.swaggeraiagent.support.RecordingAudit;
import java.util.List;
import org.junit.jupiter.api.Test;

class CapabilityRegistryServiceTest {

    private final InMemoryRegistryStore store = new InMemoryRegistryStore();
    private final RecordingAudit audit = new RecordingAudit();
    private final CapabilityRegistryService registry = new CapabilityRegistryService(store, store, store, audit,
            Fixtures.clock());

    private static final CapabilityId GET_ORDER = CapabilityId.of(ORDER_SERVICE, "getOrder");

    @Test
    void firstIngestionAddsPendingCapabilitiesAndQueuesIndexing() {
        ReconciliationResult result = reconcile(operation("getCustomerOrders", "h1", "s1", false));

        assertThat(result.added()).containsExactly(GET_ORDERS);
        assertThat(registry.find(GET_ORDERS)).get()
                .extracting(c -> c.approvalState()).isEqualTo(ApprovalState.PENDING_APPROVAL);
        assertThat(store.outbox).hasSize(1);
        assertThat(registry.versions(GET_ORDERS)).hasSize(1);
        assertThat(audit.events).anyMatch(e -> e.type().equals("REGISTRY_RECONCILED"));
    }

    @Test
    void repeatedIngestionIsIdempotent() {
        reconcile(operation("getCustomerOrders", "h1", "s1", false));
        store.outbox.clear();

        ReconciliationResult second = reconcile(operation("getCustomerOrders", "h1", "s1", false));

        assertThat(second.hasChanges()).isFalse();
        assertThat(second.unchanged()).isEqualTo(1);
        assertThat(store.outbox).isEmpty();
        assertThat(registry.versions(GET_ORDERS)).hasSize(1);
    }

    @Test
    void producesAReviewableDiff() {
        reconcile(operation("getCustomerOrders", "h1", "s1", false), operation("getOrder", "g1", "t1", false));
        ReconciliationResult diff = reconcile(operation("getCustomerOrders", "h2", "s1", false),
                operation("searchOrders", "x1", "y1", false));

        assertThat(diff.contractChanged()).containsExactly(GET_ORDERS);
        assertThat(diff.added()).containsExactly(CapabilityId.of(ORDER_SERVICE, "searchOrders"));
        assertThat(diff.removed()).containsExactly(GET_ORDER);
        assertThat(registry.find(GET_ORDER)).get().extracting(c -> c.lifecycle()).isEqualTo(Lifecycle.REMOVED);
        assertThat(registry.versions(GET_ORDERS)).extracting(v -> v.version()).containsExactly(2, 1);
        assertThat(registry.listIndexable()).hasSize(2);
    }

    @Test
    void metadataChangesAndReactivationAreReported() {
        reconcile(operation("getCustomerOrders", "h1", "s1", false), operation("getOrder", "g1", "t1", false));
        reconcile(operation("getCustomerOrders", "h1", "s1", false));
        ReconciliationResult diff = reconcile(operation("getCustomerOrders", "h1", "s2", false),
                operation("getOrder", "g1", "t1", false));

        assertThat(diff.metadataChanged()).containsExactly(GET_ORDERS);
        assertThat(diff.reactivated()).containsExactly(GET_ORDER);
    }

    @Test
    void duplicateOperationIdsFailTheReconciliation() {
        assertThatThrownBy(() -> reconcile(operation("getOrder", "a", "b", false),
                operation("getOrder", "c", "d", false)))
                .isInstanceOf(PlatformException.class)
                .extracting(e -> ((PlatformException) e).code()).isEqualTo(ErrorCode.SPEC_INVALID);
    }

    @Test
    void onlyApprovedCurrentVersionsAreExecutable() {
        reconcile(operation("getCustomerOrders", "h1", "s1", false));
        CapabilityRef v1 = new CapabilityRef(GET_ORDERS, 1);

        assertThat(registry.findExecutable(List.of(v1))).isEmpty();
        assertThatThrownBy(() -> registry.resolveExecutable(v1))
                .extracting(e -> ((PlatformException) e).code()).isEqualTo(ErrorCode.POLICY_DENIED);

        registry.decide(GET_ORDERS, 1, ApprovalDecision.APPROVE, "admin", "looks good");
        assertThat(store.approvals).containsExactly("APPROVE:" + GET_ORDERS + "@1:admin");
        ExecutableCapability executable = registry.resolveExecutable(v1);
        assertThat(executable.contract().pathTemplate()).isEqualTo("/customers/{customerId}/orders");
        assertThat(registry.findExecutable(List.of(v1))).hasSize(1);

        reconcile(operation("getCustomerOrders", "h2", "s1", false));
        assertThatThrownBy(() -> registry.resolveExecutable(v1))
                .extracting(e -> ((PlatformException) e).code()).isEqualTo(ErrorCode.STALE_CAPABILITY);
        assertThat(registry.findExecutable(List.of(v1, new CapabilityRef(GET_ORDERS, 2)))).isEmpty();
    }

    @Test
    void listsByApprovalStateAndRejectsUnknownCapabilities() {
        reconcile(operation("getCustomerOrders", "h1", "s1", false), operation("getOrder", "g1", "t1", false));
        registry.decide(GET_ORDER, 1, ApprovalDecision.REJECT, "admin", null);

        assertThat(registry.list(new CapabilityQuery(null, ApprovalState.PENDING_APPROVAL, null, 50)))
                .extracting(c -> c.id()).containsExactly(GET_ORDERS);
        assertThat(registry.list(new CapabilityQuery(ORDER_SERVICE, ApprovalState.REJECTED, null, 50)))
                .extracting(c -> c.id()).containsExactly(GET_ORDER);
        assertThatThrownBy(() -> registry.versions(CapabilityId.of(ORDER_SERVICE, "unknown")))
                .extracting(e -> ((PlatformException) e).code()).isEqualTo(ErrorCode.NOT_FOUND);
        assertThatThrownBy(() -> registry.decide(CapabilityId.of(ORDER_SERVICE, "unknown"), 1,
                ApprovalDecision.APPROVE, "admin", null)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(() -> registry.resolveExecutable(new CapabilityRef(CapabilityId.of(ORDER_SERVICE,
                "unknown"), 1))).isInstanceOf(PlatformException.class);
    }

    @Test
    void outboxEntriesCanBeCompletedOrFailed() {
        reconcile(operation("getCustomerOrders", "h1", "s1", false), operation("getOrder", "g1", "t1", false));
        var pending = registry.pendingIndexChanges(10);
        assertThat(pending).hasSize(2);

        registry.markIndexed(pending.get(0).id());
        registry.markIndexFailed(pending.get(1).id(), "x".repeat(5000));

        assertThat(registry.pendingIndexChanges(10)).hasSize(1);
        assertThat(store.failures.get(pending.get(1).id())).hasSize(1000);
    }

    private ReconciliationResult reconcile(com.swaggeraiagent.registry.api.NormalizedOperation... operations) {
        return registry.reconcile(ORDER_SERVICE, "order-management", List.of(operations));
    }
}
