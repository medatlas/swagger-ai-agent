package com.swaggeraiagent.discovery.application;

import com.swaggeraiagent.discovery.domain.ServiceSource;
import com.swaggeraiagent.shared.domain.ServiceId;
import java.util.List;
import java.util.Optional;

/** Outbound port for persisting service sources. */
public interface ServiceSourceRepository {

    Optional<ServiceSource> findById(ServiceId id);

    List<ServiceSource> findAll();

    void insert(ServiceSource source);

    void update(ServiceSource source);
}
