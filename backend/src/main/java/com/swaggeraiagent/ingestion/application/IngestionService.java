package com.swaggeraiagent.ingestion.application;

import com.swaggeraiagent.discovery.api.ServiceCatalog;
import com.swaggeraiagent.discovery.api.ServiceDescriptor;
import com.swaggeraiagent.governance.api.AuditEvent;
import com.swaggeraiagent.governance.api.AuditRecorder;
import com.swaggeraiagent.ingestion.api.IngestionApi;
import com.swaggeraiagent.ingestion.api.IngestionRunView;
import com.swaggeraiagent.ingestion.api.IngestionStatus;
import com.swaggeraiagent.registry.api.CapabilityRegistry;
import com.swaggeraiagent.registry.api.ReconciliationResult;
import com.swaggeraiagent.shared.domain.ServiceId;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Orchestrates one ingestion run. Not transactional itself: the registry reconciles atomically, and a failure at
 * any step is recorded as a FAILED run without touching the last known-good registry state.
 */
@Service
class IngestionService implements IngestionApi {

    private static final Logger log = LoggerFactory.getLogger(IngestionService.class);

    private final ServiceCatalog catalog;
    private final SpecFetcher fetcher;
    private final OpenApiNormalizer normalizer;
    private final CapabilityRegistry registry;
    private final IngestionRunRepository runs;
    private final AuditRecorder audit;
    private final Clock clock;
    private final Set<ServiceId> inFlight = ConcurrentHashMap.newKeySet();

    IngestionService(ServiceCatalog catalog, SpecFetcher fetcher, OpenApiNormalizer normalizer,
                     CapabilityRegistry registry, IngestionRunRepository runs, AuditRecorder audit, Clock clock) {
        this.catalog = catalog;
        this.fetcher = fetcher;
        this.normalizer = normalizer;
        this.registry = registry;
        this.runs = runs;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public IngestionRunView trigger(ServiceId serviceId, String actor) {
        ServiceDescriptor service = catalog.find(serviceId)
                .orElseThrow(() -> PlatformException.notFound("Service '" + serviceId + "'"));
        if (!service.enabled()) {
            throw new PlatformException(ErrorCode.CONFLICT, "Service '" + serviceId + "' is disabled");
        }
        if (!inFlight.add(serviceId)) {
            throw new PlatformException(ErrorCode.CONFLICT, "Ingestion already running for '" + serviceId + "'");
        }
        try {
            IngestionRunView run = execute(service, actor);
            runs.save(run);
            audit.record(new AuditEvent("INGESTION_" + run.status().name(), actor, null, null, null, null,
                    run.status() == IngestionStatus.FAILED ? "FAILURE" : "SUCCESS",
                    run.error() == null ? Map.of("serviceId", serviceId.value())
                            : Map.of("serviceId", serviceId.value(), "error", run.error())));
            return run;
        } finally {
            inFlight.remove(serviceId);
        }
    }

    @Override
    public List<IngestionRunView> ingestAllEnabled(String actor) {
        return catalog.listEnabled().stream()
                .map(service -> {
                    try {
                        return trigger(service.id(), actor);
                    } catch (PlatformException e) {
                        log.warn("Skipped ingestion of {}: {}", service.id(), e.getMessage());
                        return null;
                    }
                })
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    @Override
    public List<IngestionRunView> recentRuns(ServiceId serviceId, int limit) {
        return runs.findRecent(serviceId, Math.clamp(limit, 1, 100));
    }

    private IngestionRunView execute(ServiceDescriptor service, String actor) {
        UUID runId = UUID.randomUUID();
        Instant started = clock.instant();
        String specHash = null;
        try {
            FetchedSpec spec = fetcher.fetch(service.specUri());
            specHash = Hashing.sha256(spec.content());
            Optional<String> lastHash = runs.findLastSuccessfulSpecHash(service.id());
            if (lastHash.isPresent() && lastHash.get().equals(specHash)) {
                return new IngestionRunView(runId, service.id(), actor, IngestionStatus.UNCHANGED, started,
                        clock.instant(), specHash, null, List.of(), null);
            }
            ParsedSpec parsed = normalizer.normalize(spec.content());
            ReconciliationResult diff = registry.reconcile(service.id(), service.domain(), parsed.operations());
            log.info("Ingested {}: {} operations, diff={}", service.id(), parsed.operations().size(), diff);
            return new IngestionRunView(runId, service.id(), actor, IngestionStatus.SUCCEEDED, started,
                    clock.instant(), specHash, diff, parsed.warnings(), null);
        } catch (PlatformException e) {
            log.warn("Ingestion of {} failed: {} {}", service.id(), e.code(), e.getMessage());
            return new IngestionRunView(runId, service.id(), actor, IngestionStatus.FAILED, started,
                    clock.instant(), specHash, null, List.of(), e.code() + ": " + e.getMessage());
        } catch (RuntimeException e) {
            log.error("Unexpected ingestion failure for {}", service.id(), e);
            return new IngestionRunView(runId, service.id(), actor, IngestionStatus.FAILED, started,
                    clock.instant(), specHash, null, List.of(), "INTERNAL_ERROR: unexpected ingestion failure");
        }
    }
}
