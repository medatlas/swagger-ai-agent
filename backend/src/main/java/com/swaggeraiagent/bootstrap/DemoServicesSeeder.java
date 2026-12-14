package com.swaggeraiagent.bootstrap;

import com.swaggeraiagent.discovery.api.RegisterServiceCommand;
import com.swaggeraiagent.discovery.api.ServiceCatalog;
import com.swaggeraiagent.ingestion.api.IngestionApi;
import com.swaggeraiagent.shared.domain.ServiceId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Demo convenience: registers the sample services and runs a first ingestion. It deliberately does not approve
 * anything; approval stays an explicit administrator action.
 */
@Component
@Profile("demo")
class DemoServicesSeeder {

    private static final Logger log = LoggerFactory.getLogger(DemoServicesSeeder.class);
    private static final String ACTOR = "demo-seeder";

    private final DemoProperties properties;
    private final ServiceCatalog catalog;
    private final IngestionApi ingestion;

    DemoServicesSeeder(DemoProperties properties, ServiceCatalog catalog, IngestionApi ingestion) {
        this.properties = properties;
        this.catalog = catalog;
        this.ingestion = ingestion;
    }

    @EventListener(ApplicationReadyEvent.class)
    void seed() {
        for (DemoProperties.DemoService service : properties.services()) {
            ServiceId id = ServiceId.of(service.id());
            if (catalog.find(id).isEmpty()) {
                catalog.register(new RegisterServiceCommand(service.id(), service.displayName(), service.baseUrl(),
                        service.specPath(), service.domain(), service.credentialMode(), true), ACTOR);
                log.info("Registered demo service {}", id);
            }
            var run = ingestion.trigger(id, ACTOR);
            log.info("Demo ingestion of {}: {}{}", id, run.status(), run.error() == null ? "" : " - " + run.error());
        }
    }
}
