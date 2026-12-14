package com.swaggeraiagent.ingestion.infrastructure;

import com.swaggeraiagent.ingestion.api.IngestionApi;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Periodic reconciliation of all enabled services (active in the ingestion deployment profile). */
@Component
@ConditionalOnProperty(name = "agent.ingestion.scheduler-enabled", havingValue = "true", matchIfMissing = true)
class IngestionScheduler {

    private final IngestionApi ingestion;

    IngestionScheduler(IngestionApi ingestion) {
        this.ingestion = ingestion;
    }

    @Scheduled(cron = "${agent.ingestion.schedule:0 */15 * * * *}")
    void reconcileAll() {
        ingestion.ingestAllEnabled("scheduler");
    }
}
