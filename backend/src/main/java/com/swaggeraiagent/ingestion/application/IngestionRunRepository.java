package com.swaggeraiagent.ingestion.application;

import com.swaggeraiagent.ingestion.api.IngestionRunView;
import com.swaggeraiagent.shared.domain.ServiceId;
import java.util.List;
import java.util.Optional;

/** Outbound port for ingestion run history. */
public interface IngestionRunRepository {

    void save(IngestionRunView run);

    List<IngestionRunView> findRecent(ServiceId serviceId, int limit);

    Optional<String> findLastSuccessfulSpecHash(ServiceId serviceId);
}
