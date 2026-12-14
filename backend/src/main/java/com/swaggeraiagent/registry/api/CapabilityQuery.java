package com.swaggeraiagent.registry.api;

import com.swaggeraiagent.shared.domain.ServiceId;

/** Filter for administrative capability listings. Null fields are not filtered. */
public record CapabilityQuery(ServiceId serviceId, ApprovalState approvalState, Lifecycle lifecycle, int limit) {

    public CapabilityQuery {
        if (limit < 1 || limit > 500) {
            throw new IllegalArgumentException("limit must be between 1 and 500");
        }
    }
}
