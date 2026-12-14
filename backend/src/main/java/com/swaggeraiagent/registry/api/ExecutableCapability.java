package com.swaggeraiagent.registry.api;

import com.swaggeraiagent.shared.domain.CapabilityRef;
import com.swaggeraiagent.shared.domain.RiskLevel;
import com.swaggeraiagent.shared.domain.ServiceId;

/** A capability version that is active, approved and current: the only shape the executor accepts. */
public record ExecutableCapability(
        CapabilityRef ref,
        ServiceId serviceId,
        String domain,
        RiskLevel risk,
        String summary,
        String description,
        OperationContract contract) {
}
