package com.swaggeraiagent.registry.domain;

import static com.swaggeraiagent.support.Fixtures.GET_ORDERS;
import static com.swaggeraiagent.support.Fixtures.NOW;
import static com.swaggeraiagent.support.Fixtures.operation;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swaggeraiagent.registry.api.ApprovalState;
import com.swaggeraiagent.registry.api.Lifecycle;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import org.junit.jupiter.api.Test;

class CapabilityTest {

    private final Capability discovered = Capability.discovered(GET_ORDERS, "order-management",
            operation("getCustomerOrders", "h1", "s1", false), NOW);

    @Test
    void newCapabilitiesArePendingAndNotExecutable() {
        assertThat(discovered.currentVersion()).isEqualTo(1);
        assertThat(discovered.approvalState()).isEqualTo(ApprovalState.PENDING_APPROVAL);
        assertThat(discovered.isExecutableAt(1)).isFalse();
    }

    @Test
    void approvalBindsToTheExactVersion() {
        Capability approved = discovered.approve(1, NOW);
        assertThat(approved.isExecutableAt(1)).isTrue();
        assertThat(approved.isExecutableAt(2)).isFalse();

        assertThatThrownBy(() -> discovered.approve(2, NOW))
                .isInstanceOf(PlatformException.class)
                .extracting(e -> ((PlatformException) e).code()).isEqualTo(ErrorCode.STALE_CAPABILITY);
    }

    @Test
    void contractChangeCreatesNewVersionThatNeedsReapproval() {
        Capability approved = discovered.approve(1, NOW);
        var changed = operation("getCustomerOrders", "h2", "s1", false);

        assertThat(approved.classify(changed, "order-management")).isEqualTo(ChangeKind.CONTRACT_CHANGED);
        Capability next = approved.apply(changed, "order-management", ChangeKind.CONTRACT_CHANGED, NOW);
        assertThat(next.currentVersion()).isEqualTo(2);
        assertThat(next.approvalState()).isEqualTo(ApprovalState.PENDING_APPROVAL);
        assertThat(next.isExecutableAt(1)).isFalse();
        assertThat(next.isExecutableAt(2)).isFalse();
    }

    @Test
    void descriptionChangeKeepsVersionAndApproval() {
        Capability approved = discovered.approve(1, NOW);
        var reworded = operation("getCustomerOrders", "h1", "s2", false);

        assertThat(approved.classify(reworded, "order-management")).isEqualTo(ChangeKind.METADATA_CHANGED);
        Capability next = approved.apply(reworded, "order-management", ChangeKind.METADATA_CHANGED, NOW);
        assertThat(next.currentVersion()).isEqualTo(1);
        assertThat(next.isExecutableAt(1)).isTrue();
        assertThat(approved.classify(operation("getCustomerOrders", "h1", "s1", false), "order-management"))
                .isEqualTo(ChangeKind.UNCHANGED);
    }

    @Test
    void deprecatedAndRemovedCapabilitiesAreNotExecutable() {
        Capability approved = discovered.approve(1, NOW);
        var deprecatedOp = operation("getCustomerOrders", "h1", "s1", true);
        Capability deprecated = approved.apply(deprecatedOp, "order-management", ChangeKind.METADATA_CHANGED, NOW);
        assertThat(deprecated.lifecycle()).isEqualTo(Lifecycle.DEPRECATED);
        assertThat(deprecated.isExecutableAt(1)).isFalse();

        Capability removed = approved.markRemoved(NOW);
        assertThat(removed.isExecutableAt(1)).isFalse();
        assertThatThrownBy(() -> removed.approve(1, NOW)).isInstanceOf(PlatformException.class);
    }

    @Test
    void reappearanceAfterRemovalRequiresApprovalAgain() {
        Capability removed = discovered.approve(1, NOW).markRemoved(NOW);
        var same = operation("getCustomerOrders", "h1", "s1", false);

        assertThat(removed.classify(same, "order-management")).isEqualTo(ChangeKind.REACTIVATED);
        Capability back = removed.apply(same, "order-management", ChangeKind.REACTIVATED, NOW);
        assertThat(back.lifecycle()).isEqualTo(Lifecycle.ACTIVE);
        assertThat(back.approvalState()).isEqualTo(ApprovalState.PENDING_APPROVAL);
    }

    @Test
    void rejectionWithdrawsApprovalOfThatVersion() {
        Capability rejected = discovered.approve(1, NOW).reject(1, NOW);
        assertThat(rejected.approvalState()).isEqualTo(ApprovalState.REJECTED);
        assertThat(rejected.isExecutableAt(1)).isFalse();
        assertThat(rejected.approve(1, NOW).approvalState()).isEqualTo(ApprovalState.APPROVED);
    }
}
