package com.swaggeraiagent.indexing.infrastructure;

import com.swaggeraiagent.indexing.api.IndexMaintenance;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Drains the registry outbox and rebuilds the in-memory index on startup. */
@Component
class IndexSyncScheduler {

    private final IndexMaintenance maintenance;
    private final IndexProperties properties;

    IndexSyncScheduler(IndexMaintenance maintenance, IndexProperties properties) {
        this.maintenance = maintenance;
        this.properties = properties;
    }

    @EventListener(ApplicationReadyEvent.class)
    void rebuildVolatileIndex() {
        if ("memory".equals(properties.provider())) {
            maintenance.rebuild();
        }
    }

    @Scheduled(fixedDelayString = "${agent.index.sync-interval:5s}")
    void drainOutbox() {
        maintenance.synchronizePending();
    }
}
