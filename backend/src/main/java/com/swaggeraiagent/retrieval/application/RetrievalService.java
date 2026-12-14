package com.swaggeraiagent.retrieval.application;

import com.swaggeraiagent.discovery.api.ServiceCatalog;
import com.swaggeraiagent.discovery.api.ServiceDescriptor;
import com.swaggeraiagent.execution.api.ServiceHealth;
import com.swaggeraiagent.governance.api.PolicyDecisionPoint;
import com.swaggeraiagent.indexing.api.CapabilityIndex;
import com.swaggeraiagent.indexing.api.IndexHit;
import com.swaggeraiagent.registry.api.CapabilityRegistry;
import com.swaggeraiagent.registry.api.ExecutableCapability;
import com.swaggeraiagent.retrieval.api.CapabilityRetrieval;
import com.swaggeraiagent.retrieval.api.RetrievedCapability;
import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.CapabilityRef;
import com.swaggeraiagent.shared.domain.Caller;
import com.swaggeraiagent.shared.domain.ServiceId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
class RetrievalService implements CapabilityRetrieval {

    /** Over-fetch so that registry/policy filtering still leaves enough candidates. */
    private static final int OVERFETCH_FACTOR = 3;

    private final ServiceCatalog catalog;
    private final PolicyDecisionPoint policy;
    private final CapabilityIndex index;
    private final CapabilityRegistry registry;
    private final ServiceHealth health;

    RetrievalService(ServiceCatalog catalog, PolicyDecisionPoint policy, CapabilityIndex index,
                     CapabilityRegistry registry, ServiceHealth health) {
        this.catalog = catalog;
        this.policy = policy;
        this.index = index;
        this.registry = registry;
        this.health = health;
    }

    @Override
    public List<RetrievedCapability> retrieve(Caller caller, String intent, int limit) {
        List<ServiceDescriptor> services = catalog.listEnabled();
        Set<ServiceId> enabledServices = services.stream().map(ServiceDescriptor::id).collect(Collectors.toSet());
        Set<String> domains = services.stream()
                .map(ServiceDescriptor::domain)
                .filter(domain -> policy.canAccessDomain(caller, domain))
                .collect(Collectors.toSet());

        List<IndexHit> hits = index.search(intent, domains, limit * OVERFETCH_FACTOR);
        if (hits.isEmpty()) {
            return List.of();
        }
        double maxScore = hits.stream().mapToDouble(IndexHit::score).max().orElse(1);
        Map<CapabilityId, Double> vectorScores = hits.stream()
                .collect(Collectors.toMap(IndexHit::id, h -> maxScore > 0 ? h.score() / maxScore : 0,
                        Math::max));

        List<CapabilityRef> refs = hits.stream().map(h -> new CapabilityRef(h.id(), h.version())).toList();
        return registry.findExecutable(refs).stream()
                .filter(c -> enabledServices.contains(c.serviceId()))
                .filter(c -> policy.decideExecution(caller, c.ref().id(), c.domain(), c.risk()).allowed())
                .filter(c -> health.isAvailable(c.serviceId()))
                .map(c -> new RetrievedCapability(c, LexicalReranker.combine(
                        vectorScores.getOrDefault(c.ref().id(), 0.0), intent, candidateText(c))))
                .collect(Collectors.toMap(r -> r.capability().ref().id(), Function.identity(), (a, b) -> a))
                .values().stream()
                .sorted(Comparator.comparingDouble(RetrievedCapability::score).reversed())
                .limit(limit)
                .toList();
    }

    private static String candidateText(ExecutableCapability c) {
        return c.ref().id().operationId() + " " + c.summary() + " " + c.description();
    }
}
