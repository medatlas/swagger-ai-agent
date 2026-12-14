package com.swaggeraiagent.governance.api;

import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.Caller;
import com.swaggeraiagent.shared.domain.RiskLevel;

/** Published policy port. Implementations may delegate to OPA; the default is in-process. */
public interface PolicyDecisionPoint {

    /** Whether the caller may discover capabilities of the given business domain at all. */
    boolean canAccessDomain(Caller caller, String domain);

    /** Whether the caller may execute the given capability. Evaluated immediately before every call. */
    PolicyDecision decideExecution(Caller caller, CapabilityId capabilityId, String domain, RiskLevel risk);
}
