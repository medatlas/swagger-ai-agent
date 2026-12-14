package com.swaggeraiagent.registry.api;

import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.RiskLevel;
import com.swaggeraiagent.shared.domain.ServiceId;
import java.time.Instant;
import java.util.List;

/** Published summary of a capability and its current version. */
public record CapabilityView(
        CapabilityId id,
        ServiceId serviceId,
        String operationId,
        String domain,
        Lifecycle lifecycle,
        ApprovalState approvalState,
        int currentVersion,
        Integer approvedVersion,
        RiskLevel riskLevel,
        String summary,
        String description,
        List<String> tags,
        String method,
        String path,
        Instant updatedAt) {
}
