package com.swaggeraiagent.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.swaggeraiagent.discovery.api.CredentialMode;
import com.swaggeraiagent.discovery.api.RegisterServiceCommand;
import com.swaggeraiagent.discovery.api.ServiceCatalog;
import com.swaggeraiagent.indexing.api.IndexMaintenance;
import com.swaggeraiagent.ingestion.api.IngestionApi;
import com.swaggeraiagent.ingestion.api.IngestionRunView;
import com.swaggeraiagent.ingestion.api.IngestionStatus;
import com.swaggeraiagent.ingestion.application.FetchedSpec;
import com.swaggeraiagent.ingestion.application.SpecFetcher;
import com.swaggeraiagent.registry.api.ApprovalDecision;
import com.swaggeraiagent.registry.api.ApprovalState;
import com.swaggeraiagent.registry.api.CapabilityQuery;
import com.swaggeraiagent.registry.api.CapabilityRegistry;
import com.swaggeraiagent.registry.api.CapabilityView;
import com.swaggeraiagent.registry.api.Lifecycle;
import com.swaggeraiagent.retrieval.api.CapabilityRetrieval;
import com.swaggeraiagent.retrieval.api.RetrievedCapability;
import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.CapabilityRef;
import com.swaggeraiagent.shared.domain.ServiceId;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import com.swaggeraiagent.support.Fixtures;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Runs the real Flyway schema and every JDBC adapter on the main path against PostgreSQL 17:
 * register service → ingest a real Springdoc document → approve a version → index sync → retrieval.
 * Only the network fetch of the OpenAPI document is replaced. Skipped automatically when Docker is unavailable.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "agent.ingestion.scheduler-enabled=false",
        "agent.index.sync-interval=1h",
        "agent.index.provider=memory"})
class PersistenceIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @MockitoBean
    SpecFetcher specFetcher;

    @Autowired
    ServiceCatalog catalog;
    @Autowired
    IngestionApi ingestion;
    @Autowired
    CapabilityRegistry registry;
    @Autowired
    IndexMaintenance index;
    @Autowired
    CapabilityRetrieval retrieval;
    @Autowired
    JdbcClient jdbc;

    @Test
    void ingestsApprovesIndexesAndRetrievesAgainstPostgres() throws IOException {
        when(specFetcher.fetch(any())).thenReturn(new FetchedSpec(fixture("orders"), "application/json"));
        ServiceId orders = new ServiceId("order-service");
        catalog.register(new RegisterServiceCommand("order-service", "Order Service", "http://orders.internal:8081/",
                "/v3/api-docs/orders", "order-management", CredentialMode.RELAY_USER_TOKEN, true), "admin");

        IngestionRunView first = ingestion.trigger(orders, "admin");
        IngestionRunView second = ingestion.trigger(orders, "admin");

        assertThat(first.status()).isEqualTo(IngestionStatus.SUCCEEDED);
        assertThat(first.diff().added()).hasSize(3);
        assertThat(second.status()).isEqualTo(IngestionStatus.UNCHANGED);
        assertThat(ingestion.recentRuns(orders, 10)).hasSize(2);

        CapabilityId getOrder = CapabilityId.of(orders, "getOrder");
        assertThat(registry.list(new CapabilityQuery(orders, ApprovalState.PENDING_APPROVAL, Lifecycle.ACTIVE, 50)))
                .extracting(CapabilityView::operationId)
                .containsExactlyInAnyOrder("getOrder", "checkCancellationEligibility", "cancelOrder");
        assertThat(registry.versions(getOrder)).singleElement()
                .satisfies(v -> assertThat(v.contract().responseSchemaJson()).contains("orderId"));

        // Not executable until approved.
        assertThatThrownBy(() -> registry.resolveExecutable(new CapabilityRef(getOrder, 1)))
                .isInstanceOf(PlatformException.class);

        CapabilityView approved = registry.decide(getOrder, 1, ApprovalDecision.APPROVE, "admin", "read-only lookup");
        assertThat(approved.approvalState()).isEqualTo(ApprovalState.APPROVED);
        assertThat(registry.resolveExecutable(new CapabilityRef(getOrder, 1)).contract().pathTemplate())
                .isEqualTo("/orders/{orderId}");
        assertThatThrownBy(() -> registry.decide(getOrder, 2, ApprovalDecision.APPROVE, "admin", "no such version"))
                .isInstanceOf(PlatformException.class);

        index.synchronizePending();
        assertThat(retrieval.retrieve(Fixtures.alice(), "order details status line items total", 5))
                .extracting(RetrievedCapability::capability)
                .extracting(c -> c.ref().id())
                .containsExactly(getOrder); // pending capabilities are never retrievable

        assertThat(jdbc.sql("select count(*) from audit_event").query(Long.class).single()).isPositive();
    }

    @Test
    void rejectsDuplicateServiceRegistration() {
        RegisterServiceCommand command = new RegisterServiceCommand("customer-service", "Customer Service",
                "http://customers.internal:8081/", "/v3/api-docs/customers", "customer-management",
                CredentialMode.RELAY_USER_TOKEN, true);
        catalog.register(command, "admin");

        assertThatThrownBy(() -> catalog.register(command, "admin"))
                .isInstanceOfSatisfying(PlatformException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.CONFLICT));
    }

    private static String fixture(String group) throws IOException {
        try (InputStream in = PersistenceIntegrationTest.class.getResourceAsStream(
                "/openapi/commerce-demo-" + group + ".json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
