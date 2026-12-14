package com.swaggeraiagent.governance.api;

import com.swaggeraiagent.shared.domain.Caller;
import com.swaggeraiagent.shared.domain.ServiceId;

/** Per-user and per-service rate limiting for tool execution. */
public interface QuotaGuard {

    /**
     * Consumes one permit for the caller and the target service.
     *
     * @throws com.swaggeraiagent.shared.error.PlatformException with {@code QUOTA_EXCEEDED} when exhausted
     */
    void acquire(Caller caller, ServiceId serviceId);
}
