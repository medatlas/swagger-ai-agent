package com.swaggeraiagent.governance.application;

import com.swaggeraiagent.shared.domain.RiskLevel;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Governance configuration.
 *
 * @param maxExecutableRisk     highest risk level that may execute; the pilot keeps this at READ_ONLY
 * @param defaultDomainRole     role required for any domain without an explicit entry in {@code domainRoles}
 * @param domainRoles           business domain to required role
 * @param userCallsPerMinute    tool-call quota per user
 * @param serviceCallsPerMinute tool-call quota per target service (all users)
 */
@ConfigurationProperties("agent.governance")
public record GovernanceProperties(
        @DefaultValue("READ_ONLY") RiskLevel maxExecutableRisk,
        @DefaultValue("agent-user") String defaultDomainRole,
        @DefaultValue Map<String, String> domainRoles,
        @DefaultValue("60") int userCallsPerMinute,
        @DefaultValue("600") int serviceCallsPerMinute) {

    public GovernanceProperties {
        domainRoles = domainRoles == null ? Map.of() : Map.copyOf(domainRoles);
        if (userCallsPerMinute < 1 || serviceCallsPerMinute < 1) {
            throw new IllegalArgumentException("quotas must be positive");
        }
    }

    public String requiredRoleFor(String domain) {
        return domainRoles.getOrDefault(domain, defaultDomainRole);
    }
}
