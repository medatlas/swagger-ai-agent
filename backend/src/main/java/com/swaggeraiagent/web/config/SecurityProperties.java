package com.swaggeraiagent.web.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param tenantClaim    JWT claim holding the tenant identifier; tokens without it are rejected
 * @param allowedOrigins browser origins allowed to call the API (the SPA)
 */
@ConfigurationProperties("agent.security")
public record SecurityProperties(
        @DefaultValue("tenant_id") String tenantClaim,
        @DefaultValue("http://localhost:5173") List<String> allowedOrigins) {
}
