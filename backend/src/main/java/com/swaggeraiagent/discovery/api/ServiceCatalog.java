package com.swaggeraiagent.discovery.api;

import com.swaggeraiagent.shared.domain.ServiceId;
import java.util.List;
import java.util.Optional;

/** Published API of the discovery module. */
public interface ServiceCatalog {

    Optional<ServiceDescriptor> find(ServiceId id);

    List<ServiceDescriptor> listAll();

    List<ServiceDescriptor> listEnabled();

    ServiceDescriptor register(RegisterServiceCommand command, String actor);

    ServiceDescriptor update(ServiceId id, RegisterServiceCommand command, String actor);
}
