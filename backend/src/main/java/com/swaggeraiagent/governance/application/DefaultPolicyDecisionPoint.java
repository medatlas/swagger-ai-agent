package com.swaggeraiagent.governance.application;

import com.swaggeraiagent.governance.api.PolicyDecision;
import com.swaggeraiagent.governance.api.PolicyDecisionPoint;
import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.Caller;
import com.swaggeraiagent.shared.domain.RiskLevel;
import org.springframework.stereotype.Service;

/**
 * In-process policy: deny restricted operations, deny anything above the configured risk ceiling (writes are
 * disabled for the pilot) and require the domain role. Service-side authorization still applies downstream.
 */
@Service
class DefaultPolicyDecisionPoint implements PolicyDecisionPoint {

    private final GovernanceProperties properties;

    DefaultPolicyDecisionPoint(GovernanceProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean canAccessDomain(Caller caller, String domain) {
        return caller.hasRole(properties.requiredRoleFor(domain));
    }

    @Override
    public PolicyDecision decideExecution(Caller caller, CapabilityId capabilityId, String domain, RiskLevel risk) {
        if (risk == RiskLevel.RESTRICTED) {
            return PolicyDecision.deny("Capability is restricted and denied by default");
        }
        if (!risk.isAtMost(properties.maxExecutableRisk())) {
            return PolicyDecision.deny("Risk level " + risk + " exceeds the executable ceiling "
                    + properties.maxExecutableRisk());
        }
        if (!canAccessDomain(caller, domain)) {
            return PolicyDecision.deny("Caller lacks the role required for domain '" + domain + "'");
        }
        return PolicyDecision.allow();
    }
}
