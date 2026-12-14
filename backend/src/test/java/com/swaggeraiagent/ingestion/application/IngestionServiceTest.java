package com.swaggeraiagent.ingestion.application;

import static com.swaggeraiagent.support.Fixtures.ORDER_SERVICE;
import static com.swaggeraiagent.support.Fixtures.orderServiceDescriptor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swaggeraiagent.discovery.api.ServiceCatalog;
import com.swaggeraiagent.discovery.api.ServiceDescriptor;
import com.swaggeraiagent.ingestion.api.IngestionRunView;
import com.swaggeraiagent.ingestion.api.IngestionStatus;
import com.swaggeraiagent.registry.api.CapabilityRegistry;
import com.swaggeraiagent.registry.api.ReconciliationResult;
import com.swaggeraiagent.shared.domain.ServiceId;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import com.swaggeraiagent.support.Fixtures;
import com.swaggeraiagent.support.RecordingAudit;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class IngestionServiceTest {

    private static final String SPEC = """
            {"openapi":"3.0.0","info":{"title":"Orders","version":"1"},
             "paths":{"/orders/{id}":{"get":{"operationId":"getOrder",
               "parameters":[{"name":"id","in":"path","required":true,"schema":{"type":"string"}}],
               "responses":{"200":{"description":"ok"}}}}}}""";

    private final ServiceCatalog catalog = mock(ServiceCatalog.class);
    private final SpecFetcher fetcher = mock(SpecFetcher.class);
    private final CapabilityRegistry registry = mock(CapabilityRegistry.class);
    private final InMemoryRuns runs = new InMemoryRuns();
    private final RecordingAudit audit = new RecordingAudit();
    private final IngestionService ingestion = new IngestionService(catalog, fetcher, new OpenApiNormalizer(),
            registry, runs, audit, Fixtures.clock());

    @BeforeEach
    void setUp() {
        when(catalog.find(ORDER_SERVICE)).thenReturn(Optional.of(orderServiceDescriptor("http://orders:8080/")));
        when(registry.reconcile(eq(ORDER_SERVICE), eq("order-management"), anyList()))
                .thenReturn(new ReconciliationResult(List.of(), List.of(), List.of(), List.of(), List.of(), 1));
    }

    @Test
    void fetchesNormalizesAndReconciles() {
        when(fetcher.fetch(URI.create("http://orders:8080/v3/api-docs"))).thenReturn(new FetchedSpec(SPEC, "json"));

        IngestionRunView run = ingestion.trigger(ORDER_SERVICE, "admin");

        assertThat(run.status()).isEqualTo(IngestionStatus.SUCCEEDED);
        assertThat(run.diff()).isNotNull();
        assertThat(runs.saved).hasSize(1);
        assertThat(audit.events).anyMatch(e -> e.type().equals("INGESTION_SUCCEEDED"));
    }

    @Test
    void skipsReconciliationWhenTheDocumentIsUnchanged() {
        when(fetcher.fetch(any())).thenReturn(new FetchedSpec(SPEC, "json"));
        ingestion.trigger(ORDER_SERVICE, "admin");

        IngestionRunView second = ingestion.trigger(ORDER_SERVICE, "admin");

        assertThat(second.status()).isEqualTo(IngestionStatus.UNCHANGED);
        verify(registry).reconcile(eq(ORDER_SERVICE), any(), anyList());
    }

    @Test
    void failuresAreRecordedAndNeverTouchTheRegistry() {
        doThrow(new PlatformException(ErrorCode.SPEC_UNREACHABLE, "down")).when(fetcher).fetch(any());
        IngestionRunView unreachable = ingestion.trigger(ORDER_SERVICE, "scheduler");
        assertThat(unreachable.status()).isEqualTo(IngestionStatus.FAILED);
        assertThat(unreachable.error()).startsWith("SPEC_UNREACHABLE");

        doReturn(new FetchedSpec("{\"openapi\":\"2.0\"}", "json")).when(fetcher).fetch(any());
        assertThat(ingestion.trigger(ORDER_SERVICE, "scheduler").error()).startsWith("SPEC_INVALID");

        doThrow(new IllegalStateException("bug")).when(fetcher).fetch(any());
        assertThat(ingestion.trigger(ORDER_SERVICE, "scheduler").error()).startsWith("INTERNAL_ERROR");

        verify(registry, never()).reconcile(any(), any(), anyList());
        assertThat(audit.events).allMatch(e -> e.outcome().equals("FAILURE"));
    }

    @Test
    void rejectsUnknownOrDisabledServices() {
        when(catalog.find(ServiceId.of("missing"))).thenReturn(Optional.empty());
        assertThatThrownBy(() -> ingestion.trigger(ServiceId.of("missing"), "admin"))
                .extracting(e -> ((PlatformException) e).code()).isEqualTo(ErrorCode.NOT_FOUND);

        ServiceDescriptor enabled = orderServiceDescriptor("http://orders:8080/");
        ServiceDescriptor disabled = new ServiceDescriptor(enabled.id(), enabled.displayName(), enabled.baseUrl(),
                enabled.specPath(), enabled.domain(), enabled.credentialMode(), false, enabled.createdAt(),
                enabled.updatedAt());
        when(catalog.find(ORDER_SERVICE)).thenReturn(Optional.of(disabled));
        assertThatThrownBy(() -> ingestion.trigger(ORDER_SERVICE, "admin"))
                .extracting(e -> ((PlatformException) e).code()).isEqualTo(ErrorCode.CONFLICT);
    }

    @Test
    void ingestsAllEnabledServicesAndSkipsFailuresToStart() {
        when(fetcher.fetch(any())).thenReturn(new FetchedSpec(SPEC, "json"));
        ServiceDescriptor ghost = new ServiceDescriptor(ServiceId.of("ghost"), "Ghost", URI.create("http://g/"),
                "/v3/api-docs", "x", orderServiceDescriptor("http://g/").credentialMode(), true, Fixtures.NOW,
                Fixtures.NOW);
        when(catalog.listEnabled()).thenReturn(List.of(orderServiceDescriptor("http://orders:8080/"), ghost));
        when(catalog.find(ServiceId.of("ghost"))).thenReturn(Optional.empty());

        assertThat(ingestion.ingestAllEnabled("scheduler")).hasSize(1);
        assertThat(ingestion.recentRuns(ORDER_SERVICE, 500)).hasSize(1);
    }

    static final class InMemoryRuns implements IngestionRunRepository {
        final List<IngestionRunView> saved = new ArrayList<>();

        @Override
        public void save(IngestionRunView run) {
            saved.add(run);
        }

        @Override
        public List<IngestionRunView> findRecent(ServiceId serviceId, int limit) {
            return saved.stream().filter(r -> r.serviceId().equals(serviceId)).limit(limit).toList();
        }

        @Override
        public Optional<String> findLastSuccessfulSpecHash(ServiceId serviceId) {
            return saved.stream().filter(r -> r.status() == IngestionStatus.SUCCEEDED)
                    .reduce((a, b) -> b).map(IngestionRunView::specHash);
        }
    }
}
