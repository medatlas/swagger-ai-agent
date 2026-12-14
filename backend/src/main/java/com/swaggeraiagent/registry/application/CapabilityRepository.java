package com.swaggeraiagent.registry.application;

import com.swaggeraiagent.registry.api.CapabilityQuery;
import com.swaggeraiagent.registry.api.CapabilityVersionView;
import com.swaggeraiagent.registry.api.OperationContract;
import com.swaggeraiagent.registry.domain.Capability;
import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.ServiceId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Outbound port for capability persistence. */
public interface CapabilityRepository {

    Optional<Capability> findById(CapabilityId id);

    List<Capability> findByService(ServiceId serviceId);

    List<Capability> find(CapabilityQuery query);

    List<Capability> findNotRemoved();

    void insert(Capability capability);

    /**
     * Updates with optimistic locking on {@link Capability#rowVersion()}.
     *
     * @throws com.swaggeraiagent.shared.error.PlatformException {@code CONFLICT} on concurrent modification
     */
    void update(Capability capability);

    void insertVersion(CapabilityId id, int version, String contractHash, OperationContract contract, Instant at);

    Optional<OperationContract> findContract(CapabilityId id, int version);

    List<CapabilityVersionView> findVersions(CapabilityId id);
}
