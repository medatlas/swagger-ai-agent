package com.swaggeraiagent.ingestion.api;

import com.swaggeraiagent.shared.domain.ServiceId;
import java.util.List;

/** Published API of the ingestion module. */
public interface IngestionApi {

    IngestionRunView trigger(ServiceId serviceId, String actor);

    List<IngestionRunView> ingestAllEnabled(String actor);

    List<IngestionRunView> recentRuns(ServiceId serviceId, int limit);
}
