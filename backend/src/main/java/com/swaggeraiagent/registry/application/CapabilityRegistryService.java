package com.swaggeraiagent.registry.application;

import com.swaggeraiagent.governance.api.AuditEvent;
import com.swaggeraiagent.governance.api.AuditRecorder;
import com.swaggeraiagent.registry.api.ApprovalDecision;
import com.swaggeraiagent.registry.api.CapabilityQuery;
import com.swaggeraiagent.registry.api.CapabilityRegistry;
import com.swaggeraiagent.registry.api.CapabilityVersionView;
import com.swaggeraiagent.registry.api.CapabilityView;
import com.swaggeraiagent.registry.api.ExecutableCapability;
import com.swaggeraiagent.registry.api.IndexChange;
import com.swaggeraiagent.registry.api.Lifecycle;
import com.swaggeraiagent.registry.api.NormalizedOperation;
import com.swaggeraiagent.registry.api.OperationContract;
import com.swaggeraiagent.registry.api.ReconciliationResult;
import com.swaggeraiagent.registry.domain.Capability;
import com.swaggeraiagent.registry.domain.ChangeKind;
import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.CapabilityRef;
import com.swaggeraiagent.shared.domain.ServiceId;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CapabilityRegistryService implements CapabilityRegistry {

    private static final int MAX_ERROR_LENGTH = 1000;

    private final CapabilityRepository capabilities;
    private final IndexOutbox outbox;
    private final ApprovalLog approvals;
    private final AuditRecorder audit;
    private final Clock clock;

    CapabilityRegistryService(CapabilityRepository capabilities, IndexOutbox outbox, ApprovalLog approvals,
                              AuditRecorder audit, Clock clock) {
        this.capabilities = capabilities;
        this.outbox = outbox;
        this.approvals = approvals;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional
    public ReconciliationResult reconcile(ServiceId serviceId, String domain, List<NormalizedOperation> operations) {
        Instant now = clock.instant();
        Map<CapabilityId, Capability> existing = capabilities.findByService(serviceId).stream()
                .collect(Collectors.toMap(Capability::id, Function.identity()));
        List<CapabilityId> added = new ArrayList<>();
        List<CapabilityId> contractChanged = new ArrayList<>();
        List<CapabilityId> metadataChanged = new ArrayList<>();
        List<CapabilityId> reactivated = new ArrayList<>();
        List<CapabilityId> removed = new ArrayList<>();
        Set<CapabilityId> seen = new HashSet<>();
        int unchanged = 0;

        for (NormalizedOperation op : operations) {
            CapabilityId id = CapabilityId.of(serviceId, op.operationId());
            if (!seen.add(id)) {
                throw new PlatformException(ErrorCode.SPEC_INVALID, "Duplicate operationId " + op.operationId());
            }
            Capability current = existing.get(id);
            if (current == null) {
                Capability created = Capability.discovered(id, domain, op, now);
                capabilities.insert(created);
                capabilities.insertVersion(id, 1, op.contractHash(), op.contract(), now);
                outbox.enqueue(id, now);
                added.add(id);
                continue;
            }
            ChangeKind kind = current.classify(op, domain);
            if (kind == ChangeKind.UNCHANGED) {
                unchanged++;
                continue;
            }
            Capability next = current.apply(op, domain, kind, now);
            capabilities.update(next);
            outbox.enqueue(id, now);
            switch (kind) {
                case CONTRACT_CHANGED -> {
                    capabilities.insertVersion(id, next.currentVersion(), op.contractHash(), op.contract(), now);
                    contractChanged.add(id);
                }
                case METADATA_CHANGED -> metadataChanged.add(id);
                case REACTIVATED -> reactivated.add(id);
                case UNCHANGED -> throw new IllegalStateException("unreachable");
            }
        }

        for (Capability capability : existing.values()) {
            if (!seen.contains(capability.id()) && capability.lifecycle() != Lifecycle.REMOVED) {
                capabilities.update(capability.markRemoved(now));
                outbox.enqueue(capability.id(), now);
                removed.add(capability.id());
            }
        }

        ReconciliationResult result = new ReconciliationResult(added, contractChanged, metadataChanged,
                reactivated, removed, unchanged);
        audit.record(AuditEvent.system("REGISTRY_RECONCILED", "SUCCESS", Map.of(
                "serviceId", serviceId.value(),
                "added", added.size(),
                "contractChanged", contractChanged.size(),
                "metadataChanged", metadataChanged.size(),
                "reactivated", reactivated.size(),
                "removed", removed.size(),
                "unchanged", unchanged)));
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CapabilityView> find(CapabilityId id) {
        return capabilities.findById(id).map(CapabilityRegistryService::toView);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CapabilityView> list(CapabilityQuery query) {
        return capabilities.find(query).stream().map(CapabilityRegistryService::toView).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CapabilityVersionView> versions(CapabilityId id) {
        if (capabilities.findById(id).isEmpty()) {
            throw PlatformException.notFound("Capability '" + id + "'");
        }
        return capabilities.findVersions(id);
    }

    @Override
    @Transactional
    public CapabilityView decide(CapabilityId id, int version, ApprovalDecision decision, String actor,
                                 String reason) {
        Capability current = capabilities.findById(id)
                .orElseThrow(() -> PlatformException.notFound("Capability '" + id + "'"));
        Instant now = clock.instant();
        Capability next = decision == ApprovalDecision.APPROVE ? current.approve(version, now)
                : current.reject(version, now);
        capabilities.update(next);
        approvals.append(id, version, decision, actor, reason, now);
        outbox.enqueue(id, now);
        audit.record(new AuditEvent("CAPABILITY_" + decision.name(), actor, null, null, id.value(), version,
                "SUCCESS", reason == null ? Map.of() : Map.of("reason", reason)));
        return toView(next);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ExecutableCapability> findExecutable(Collection<CapabilityRef> refs) {
        List<ExecutableCapability> result = new ArrayList<>();
        for (CapabilityRef ref : refs) {
            capabilities.findById(ref.id())
                    .filter(c -> c.isExecutableAt(ref.version()))
                    .flatMap(c -> capabilities.findContract(c.id(), ref.version()).map(k -> toExecutable(c, k)))
                    .ifPresent(result::add);
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public ExecutableCapability resolveExecutable(CapabilityRef ref) {
        Capability capability = capabilities.findById(ref.id())
                .orElseThrow(() -> PlatformException.notFound("Capability '" + ref.id() + "'"));
        if (capability.currentVersion() != ref.version() || capability.lifecycle() != Lifecycle.ACTIVE) {
            throw new PlatformException(ErrorCode.STALE_CAPABILITY, ref + " is no longer the active version");
        }
        if (!capability.isExecutableAt(ref.version())) {
            throw new PlatformException(ErrorCode.POLICY_DENIED, ref + " is not approved for execution");
        }
        OperationContract contract = capabilities.findContract(ref.id(), ref.version())
                .orElseThrow(() -> new PlatformException(ErrorCode.INTERNAL_ERROR, "Contract missing for " + ref));
        return toExecutable(capability, contract);
    }

    @Override
    @Transactional(readOnly = true)
    public List<IndexChange> pendingIndexChanges(int limit) {
        return outbox.pending(limit);
    }

    @Override
    @Transactional
    public void markIndexed(long changeId) {
        outbox.markDone(changeId, clock.instant());
    }

    @Override
    @Transactional
    public void markIndexFailed(long changeId, String error) {
        String safe = error == null ? "unknown" : error.substring(0, Math.min(error.length(), MAX_ERROR_LENGTH));
        outbox.markFailed(changeId, safe);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CapabilityView> listIndexable() {
        return capabilities.findNotRemoved().stream().map(CapabilityRegistryService::toView).toList();
    }

    private static ExecutableCapability toExecutable(Capability c, OperationContract contract) {
        return new ExecutableCapability(new CapabilityRef(c.id(), c.currentVersion()), c.id().serviceId(),
                c.domain(), c.riskLevel(), c.summary(), c.description(), contract);
    }

    static CapabilityView toView(Capability c) {
        return new CapabilityView(c.id(), c.id().serviceId(), c.id().operationId(), c.domain(), c.lifecycle(),
                c.approvalState(), c.currentVersion(), c.approvedVersion(), c.riskLevel(), c.summary(),
                c.description(), c.tags(), c.method(), c.path(), c.updatedAt());
    }
}
