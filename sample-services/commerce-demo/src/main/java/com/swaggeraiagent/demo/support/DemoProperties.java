package com.swaggeraiagent.demo.support;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param tenantClaim JWT claim that carries the caller's tenant
 */
@ConfigurationProperties("demo")
public record DemoProperties(String tenantClaim) {

    public DemoProperties {
        tenantClaim = tenantClaim == null || tenantClaim.isBlank() ? "tenant_id" : tenantClaim;
    }
}
