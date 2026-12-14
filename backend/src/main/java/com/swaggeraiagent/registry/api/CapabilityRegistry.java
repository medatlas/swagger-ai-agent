package com.swaggeraiagent.registry.api;

import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.CapabilityRef;
import com.swaggeraiagent.shared.domain.ServiceId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Published API of the capability registry. */
public interface CapabilityRegistry {

    /** Idempotently reconciles a service's operations; registry rows and index outbox are written atomically. */
    ReconciliationResult reconcile(ServiceId serviceId, String domain, List<NormalizedOperation> operations);

    Optional<CapabilityView> find(CapabilityId id);

    List<CapabilityView> list(CapabilityQuery query);

    List<CapabilityVersionView> versions(CapabilityId id);

    CapabilityView decide(CapabilityId id, int version, ApprovalDecision decision, String actor, String reason);

    /** Returns only refs that are active, approved and equal to the current version; others are dropped. */
    List<ExecutableCapability> findExecutable(Collection<CapabilityRef> refs);

    /**
     * Resolves one ref for execution.
     *
     * @throws com.swaggeraiagent.shared.error.PlatformException {@code NOT_FOUND}, {@code STALE_CAPABILITY} or
     *                                                           {@code POLICY_DENIED} (not approved)
     */
    ExecutableCapability resolveExecutable(CapabilityRef ref);

    List<IndexChange> pendingIndexChanges(int limit);

    void markIndexed(long changeId);

    void markIndexFailed(long changeId, String error);

    /** All capabilities that are not REMOVED, used for full index rebuilds. */
    List<CapabilityView> listIndexable();
}
