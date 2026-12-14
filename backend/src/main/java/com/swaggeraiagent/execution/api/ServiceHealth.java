package com.swaggeraiagent.execution.api;

import com.swaggeraiagent.shared.domain.ServiceId;

/** Runtime health, tracked separately from contracts. Unhealthy services are excluded from tool sets. */
public interface ServiceHealth {

    boolean isAvailable(ServiceId serviceId);
}
