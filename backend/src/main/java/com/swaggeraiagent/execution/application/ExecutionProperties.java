package com.swaggeraiagent.execution.application;

import java.time.Duration;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * @param allowedHosts     global destination allowlist; when non-empty a registered base URL must also be listed
 * @param sensitiveFields  response fields (case/punctuation-insensitive) that are redacted before model use
 * @param failureThreshold consecutive failures that mark a service unavailable
 * @param openDuration     how long an unavailable service is excluded
 */
@ConfigurationProperties("agent.execution")
public record ExecutionProperties(
        @DefaultValue("3s") Duration connectTimeout,
        @DefaultValue("10s") Duration readTimeout,
        @DefaultValue("512KB") DataSize maxResponseSize,
        @DefaultValue("12000") int maxOutputChars,
        @DefaultValue Set<String> allowedHosts,
        @DefaultValue({"password", "secret", "token", "accesstoken", "refreshtoken", "apikey", "authorization",
                "ssn", "socialsecuritynumber", "cardnumber", "cvv", "iban", "dateofbirth"}) Set<String> sensitiveFields,
        @DefaultValue("3") int failureThreshold,
        @DefaultValue("30s") Duration openDuration,
        @DefaultValue("X-Tenant-Id") String tenantHeader) {

    public ExecutionProperties {
        allowedHosts = allowedHosts == null ? Set.of() : Set.copyOf(allowedHosts);
        sensitiveFields = sensitiveFields == null ? Set.of() : Set.copyOf(sensitiveFields);
    }
}
