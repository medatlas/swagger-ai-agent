package com.swaggeraiagent.registry.application;

import com.swaggeraiagent.registry.api.ApprovalDecision;
import com.swaggeraiagent.registry.api.CapabilityQuery;
import com.swaggeraiagent.registry.api.CapabilityVersionView;
import com.swaggeraiagent.registry.api.IndexChange;
import com.swaggeraiagent.registry.api.Lifecycle;
import com.swaggeraiagent.registry.api.OperationContract;
import com.swaggeraiagent.registry.domain.Capability;
import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.ServiceId;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** In-memory implementation of the registry ports, including optimistic locking semantics. */
class InMemoryRegistryStore implements CapabilityRepository, IndexOutbox, ApprovalLog {

    final Map<CapabilityId, Capability> capabilities = new LinkedHashMap<>();
    final Map<String, CapabilityVersionView> versions = new LinkedHashMap<>();
    final List<IndexChange> outbox = new ArrayList<>();
    final List<String> approvals = new ArrayList<>();
    final Map<Long, String> failures = new LinkedHashMap<>();
    private long nextOutboxId = 1;

    @Override
    public Optional<Capability> findById(CapabilityId id) {
        return Optional.ofNullable(capabilities.get(id));
    }

    @Override
    public List<Capability> findByService(ServiceId serviceId) {
        return capabilities.values().stream().filter(c -> c.id().serviceId().equals(serviceId)).toList();
    }

    @Override
    public List<Capability> find(CapabilityQuery query) {
        return capabilities.values().stream()
                .filter(c -> query.serviceId() == null || c.id().serviceId().equals(query.serviceId()))
                .filter(c -> query.lifecycle() == null || c.lifecycle() == query.lifecycle())
                .filter(c -> query.approvalState() == null || c.approvalState() == query.approvalState())
                .limit(query.limit())
                .toList();
    }

    @Override
    public List<Capability> findNotRemoved() {
        return capabilities.values().stream().filter(c -> c.lifecycle() != Lifecycle.REMOVED).toList();
    }

    @Override
    public void insert(Capability capability) {
        capabilities.put(capability.id(), capability);
    }

    @Override
    public void update(Capability c) {
        Capability stored = capabilities.get(c.id());
        if (stored == null || stored.rowVersion() != c.rowVersion()) {
            throw new PlatformException(ErrorCode.CONFLICT, "concurrent modification");
        }
        capabilities.put(c.id(), new Capability(c.id(), c.domain(), c.lifecycle(), c.currentVersion(),
                c.approvedVersion(), c.rejectedVersion(), c.riskLevel(), c.summary(), c.description(), c.tags(),
                c.method(), c.path(), c.contractHash(), c.semanticHash(), c.createdAt(), c.updatedAt(),
                c.rowVersion() + 1));
    }

    @Override
    public void insertVersion(CapabilityId id, int version, String contractHash, OperationContract contract,
                              Instant at) {
        versions.put(id + "@" + version, new CapabilityVersionView(id, version, contractHash, contract, at));
    }

    @Override
    public Optional<OperationContract> findContract(CapabilityId id, int version) {
        return Optional.ofNullable(versions.get(id + "@" + version)).map(CapabilityVersionView::contract);
    }

    @Override
    public List<CapabilityVersionView> findVersions(CapabilityId id) {
        return versions.values().stream().filter(v -> v.id().equals(id))
                .sorted(Comparator.comparingInt(CapabilityVersionView::version).reversed()).toList();
    }

    @Override
    public void enqueue(CapabilityId id, Instant at) {
        outbox.add(new IndexChange(nextOutboxId++, id, 0));
    }

    @Override
    public List<IndexChange> pending(int limit) {
        return outbox.stream().limit(limit).toList();
    }

    @Override
    public void markDone(long changeId, Instant at) {
        outbox.removeIf(c -> c.id() == changeId);
    }

    @Override
    public void markFailed(long changeId, String error) {
        failures.put(changeId, error);
    }

    @Override
    public void append(CapabilityId id, int version, ApprovalDecision decision, String actor, String reason,
                       Instant at) {
        approvals.add(decision + ":" + id + "@" + version + ":" + actor);
    }
}
