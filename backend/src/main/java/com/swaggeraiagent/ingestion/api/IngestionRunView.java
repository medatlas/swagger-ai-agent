package com.swaggeraiagent.ingestion.api;

import com.swaggeraiagent.registry.api.ReconciliationResult;
import com.swaggeraiagent.shared.domain.ServiceId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Result of one ingestion run.
 *
 * @param diff reviewable diff; {@code null} unless {@code status} is SUCCEEDED
 */
public record IngestionRunView(
        UUID id,
        ServiceId serviceId,
        String triggeredBy,
        IngestionStatus status,
        Instant startedAt,
        Instant finishedAt,
        String specHash,
        ReconciliationResult diff,
        List<String> warnings,
        String error) {

    public IngestionRunView {
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }
}
