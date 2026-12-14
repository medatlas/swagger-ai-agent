package com.swaggeraiagent.discovery.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swaggeraiagent.discovery.api.CredentialMode;
import com.swaggeraiagent.discovery.api.RegisterServiceCommand;
import com.swaggeraiagent.discovery.domain.ServiceSource;
import com.swaggeraiagent.shared.domain.ServiceId;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import com.swaggeraiagent.support.Fixtures;
import com.swaggeraiagent.support.RecordingAudit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ServiceCatalogServiceTest {

    private final InMemorySources sources = new InMemorySources();
    private final RecordingAudit audit = new RecordingAudit();
    private final ServiceCatalogService catalog = new ServiceCatalogService(sources, audit, Fixtures.clock());

    @Test
    void registersListsAndUpdatesServices() {
        catalog.register(command("order-service", true), "admin");
        catalog.register(command("legacy-service", false), "admin");

        assertThat(catalog.listAll()).hasSize(2);
        assertThat(catalog.listEnabled()).extracting(s -> s.id().value()).containsExactly("order-service");
        assertThat(catalog.find(ServiceId.of("order-service"))).get()
                .satisfies(s -> assertThat(s.specUri()).hasToString("http://orders:8080/v3/api-docs"));

        catalog.update(ServiceId.of("legacy-service"), command("legacy-service", true), "admin");
        assertThat(catalog.listEnabled()).hasSize(2);
        assertThat(audit.events).extracting(e -> e.type())
                .containsExactly("SERVICE_REGISTERED", "SERVICE_REGISTERED", "SERVICE_UPDATED");
    }

    @Test
    void rejectsDuplicatesUnknownServicesAndInvalidIds() {
        catalog.register(command("order-service", true), "admin");

        assertThatThrownBy(() -> catalog.register(command("order-service", true), "admin"))
                .extracting(e -> ((PlatformException) e).code()).isEqualTo(ErrorCode.CONFLICT);
        assertThatThrownBy(() -> catalog.update(ServiceId.of("missing"), command("missing", true), "admin"))
                .extracting(e -> ((PlatformException) e).code()).isEqualTo(ErrorCode.NOT_FOUND);
        assertThatThrownBy(() -> catalog.register(command("Bad Id", true), "admin"))
                .extracting(e -> ((PlatformException) e).code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
    }

    private static RegisterServiceCommand command(String id, boolean enabled) {
        return new RegisterServiceCommand(id, "Name", "http://orders:8080", "/v3/api-docs", "order-management",
                CredentialMode.RELAY_USER_TOKEN, enabled);
    }

    static final class InMemorySources implements ServiceSourceRepository {
        private final Map<ServiceId, ServiceSource> store = new LinkedHashMap<>();

        @Override
        public Optional<ServiceSource> findById(ServiceId id) {
            return Optional.ofNullable(store.get(id));
        }

        @Override
        public List<ServiceSource> findAll() {
            return new ArrayList<>(store.values());
        }

        @Override
        public void insert(ServiceSource source) {
            store.put(source.id(), source);
        }

        @Override
        public void update(ServiceSource source) {
            store.put(source.id(), source);
        }
    }
}
